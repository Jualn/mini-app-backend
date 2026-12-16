package cn.jualn.miniapp.module.audit.service.review;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.common.pagination.QueryBoundCursor;
import cn.jualn.miniapp.module.audit.entity.ContentAuditLog;
import cn.jualn.miniapp.module.audit.mapper.AdminReviewRow;
import cn.jualn.miniapp.module.audit.mapper.AdminReviewSummaryRow;
import cn.jualn.miniapp.module.audit.mapper.ContentAuditLogMapper;
import cn.jualn.miniapp.module.audit.model.AuditScene;
import cn.jualn.miniapp.module.audit.model.AuditSource;
import cn.jualn.miniapp.module.audit.model.AuditStatus;
import cn.jualn.miniapp.module.audit.model.ReviewAttachment;
import cn.jualn.miniapp.module.audit.service.safety.ContentSafetyReviewService;
import cn.jualn.miniapp.module.content.model.ManagementTarget;
import cn.jualn.miniapp.module.content.service.target.GrowthManagementTargets;
import cn.jualn.miniapp.module.media.service.growth.GrowthMediaService;
import cn.jualn.miniapp.module.media.service.delivery.MediaDeliveryUrls;
import cn.jualn.miniapp.module.post.service.growth.GrowthProblems;
import cn.jualn.miniapp.module.post.PostProblems;
import cn.jualn.miniapp.module.post.service.growth.GrowthRecordAccess;
import cn.jualn.miniapp.module.user.enums.UserStatus;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/** Current review queue, scoped detail and the evidence that was actually recorded. */
@Service
public class AdminReviewQueries {
    private final ObjectProvider<MediaDeliveryUrls> deliveryUrls;
    private final GrowthManagementTargets growth;
    private final GrowthMediaService growthMedia;
    private final ContentSafetyReviewService reviews;
    private final ContentSafetyAuthorization reviewAccess;
    private final ReviewTargetAccess targets;
    private final GrowthRecordAccess growthAccess;
    private final ContentAuditLogMapper contentAuditLogMapper;
    private final WechatReviewHistory history;

    AdminReviewQueries(ObjectProvider<MediaDeliveryUrls> deliveryUrls,
                       GrowthManagementTargets growth,
                       GrowthMediaService growthMedia,
                       ContentSafetyReviewService reviews, ContentSafetyAuthorization reviewAccess,
                       ReviewTargetAccess targets, GrowthRecordAccess growthAccess,
                       ContentAuditLogMapper contentAuditLogMapper, ObjectMapper objectMapper) {
        this.deliveryUrls = deliveryUrls;
        this.growth = growth;
        this.growthMedia = growthMedia;
        this.reviews = reviews;
        this.reviewAccess = reviewAccess;
        this.targets = targets;
        this.growthAccess = growthAccess;
        this.contentAuditLogMapper = contentAuditLogMapper;
        this.history = new WechatReviewHistory(objectMapper);
    }

    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 100;
    private static final String SOURCE_PRE_PUBLICATION = "pre-publication";

    private String previewUrl(String url) {
        return url != null && url.contains(MediaDeliveryUrls.PATH) ? deliveryUrls.getObject().adminVariant(url) : url;
    }

    public ReviewQueuePage pageReviews(ReviewQueueQuery query) {
        boolean growthQuery=query!=null && GrowthRecordAccess.growthFilter(query.getGrowthType(),query.getGrowthOrganizationId());
        long growthActor=AdminStpUtil.STP_LOGIC.getLoginIdAsLong();
        var growthOrgs=growthQuery?growthAccess.organizations(growthActor,"POST_SAFETY_REVIEW","review:read"):List.<String>of();
        if(growthQuery && (growthOrgs.isEmpty() || query.getGrowthOrganizationId()!=null && !growthOrgs.contains(query.getGrowthOrganizationId())))throw GrowthProblems.missing();
        if(growthQuery && query.getGrowthType()!=null && !Set.of("ALL","GROWTH","POLITICAL_BIRTHDAY").contains(query.getGrowthType()))throw PostProblems.invalid("growthType","INVALID_VALUE","Invalid growth type");
        List<String> namespaces = growthQuery?List.of("POST"):readableNamespaces();

        ReviewQueueQuery actual = query == null ? ReviewQueueQuery.builder().build() : query;
        int pageSize = normalizePageSize(actual.getPageSize());
        String tab = StringUtils.hasText(actual.getTab()) ? actual.getTab() : "pending";
        String sort = StringUtils.hasText(actual.getSort()) ? actual.getSort() : "priority";
        String keyword = trimToNull(actual.getKeyword());
        Integer targetType = parseTargetType(actual.getTargetType());
        String cursorContext=sort+":"+QueryBoundCursor.fingerprint(Arrays.asList(growthActor,actual.getKeyword(),actual.getTargetType(),actual.getRiskLevel(),actual.getTab(),actual.getGrowthType(),actual.getGrowthOrganizationId()));
        Cursor cursor = decodeCursor(actual.getCursor(), cursorContext);

        // 当前入队条件就是微信 wx_result=1，本地统一归为高风险。
        boolean supportedRiskFilter = !StringUtils.hasText(actual.getRiskLevel())
                || "high".equals(actual.getRiskLevel());
        List<AdminReviewRow> rows = supportedRiskFilter
                ? (growthQuery?contentAuditLogMapper.selectGrowthReviewPage(keyword,parseId(keyword),targetType,tab,sort,cursor==null?null:cursor.submittedAt(),cursor==null?null:cursor.taskId(),pageSize+1,namespaces,actual.getGrowthType(),actual.getGrowthOrganizationId(),growthOrgs):contentAuditLogMapper.selectAdminReviewPage(
                        keyword,
                        parseId(keyword),
                        targetType,
                        tab,
                        sort,
                        cursor == null ? null : cursor.submittedAt(),
                        cursor == null ? null : cursor.taskId(),
                        pageSize + 1, namespaces))
                : new ArrayList<>();
        long total = supportedRiskFilter
                ? (growthQuery?contentAuditLogMapper.countGrowthReviews(keyword,parseId(keyword),targetType,tab,namespaces,actual.getGrowthType(),actual.getGrowthOrganizationId(),growthOrgs):contentAuditLogMapper.countAdminReviews(keyword, parseId(keyword), targetType, tab, namespaces))
                : 0L;
        boolean hasMore = rows.size() > pageSize;
        if (hasMore) {
            rows = rows.subList(0, pageSize);
        }
        List<ReviewQueueItem> items = rows.stream().map(this::toQueueItem).toList();
        var locations=growth.locations(items.stream().map(i->new ManagementTarget.Reference(i.getTargetType(),i.getTargetId())).toList());
        for (var item : items) {
            var resolved = locations.get(item.getTargetType() + ":" + item.getTargetId());
            var link = resolved.growth();
            if (growthQuery != (link != null) || link != null && !growthOrgs.contains(link.organizationId()))
                throw GrowthProblems.missing();
            item.setManagementTarget(resolved.target());
            item.setGrowthRecord(link);
        }
        AdminReviewSummaryRow summary = growthQuery ? contentAuditLogMapper.selectGrowthReviewSummary(namespaces,actual.getGrowthType(),actual.getGrowthOrganizationId(),growthOrgs) : namespaces == null ? contentAuditLogMapper.selectAdminReviewSummary()
                : contentAuditLogMapper.selectScopedReviewSummary(namespaces);
        long pending = summary == null ? 0L : valueOrZero(summary.getPending());
        var page = ReviewQueuePage.builder()
                .items(items)
                .total(total)
                .summary(ReviewQueuePage.Summary.builder()
                        .pending(pending)
                        .highRisk(pending)
                        .todayCompleted(summary == null ? 0L : valueOrZero(summary.getTodayCompleted()))
                        .oldestWaitingMinutes(oldestWaitingMinutes(summary))
                        .build())
                .hasMore(hasMore)
                .nextCursor(rows.isEmpty() ? null : encodeCursor(rows.get(rows.size() - 1), cursorContext))
                .pageSize(pageSize)
                .build();
        items.forEach(this::captureWaitingMinutes);
        return page;
    }

    private List<String> readableNamespaces() {
        long actor=AdminStpUtil.STP_LOGIC.getLoginIdAsLong();
        return reviewAccess.readable(actor);
    }


    public ReviewDetail getReviewDetail(Long taskId) {
        if (taskId == null) {
            throw ContractProblemException.badRequest("审核任务ID不能为空");
        }
        AdminReviewRow row = contentAuditLogMapper.selectAdminReviewDetail(taskId);
        if (row == null) {
            throw ContractProblemException.notFound("审核任务不存在");
        }
        targets.authorizeReview(AdminStpUtil.STP_LOGIC.getLoginIdAsLong(),row.getTargetType(),row.getTargetId(),false);
        ReviewDetail detail = new ReviewDetail();
        copyItem(row, detail);
        var resolved = growth.resolve(targetTypeKey(row.getTargetType()), row.getTargetId());
        detail.setManagementTarget(resolved.target());
        detail.setGrowthRecord(resolved.growth());
        var round = reviews.find(taskId);
        if (round != null) {
            targets.authorizeRound(round, AdminStpUtil.STP_LOGIC.getLoginIdAsLong(), false);
            detail.setQaContext(reviews.qaContext(round));
            if (round.getGrowthOrganizationId() != null) {
                String state = switch (round.getState()) {
                    case "approved" -> "PASSED";
                    case "rejected" -> "REJECTED";
                    case "pending" -> "REVIEW_REQUIRED";
                    case "check-failed" -> "CHECK_FAILED";
                    default -> "CHECKING";
                };
                detail.setGrowthMedia(growthMedia.evidence(reviews.attachments(round).stream()
                        .map(ReviewAttachment::getUrl).toList(), state));
            }
            detail.setContent(round.getSnapshotContent());
            detail.setAttachments(reviews.attachments(round).stream().map(attachment -> {
                attachment.setUrl(previewUrl(attachment.getUrl()));
                return attachment;
            }).toList());
            detail.setEvidence(reviews.evidence(round));
        } else {
            // Do not reconstruct absent historical evidence from current media or content.
            detail.setContent("");
            detail.setAttachments(List.of());
        }
        if (detail.getGrowthRecord() != null) detail.setAttachments(List.of());
        if (round == null || !round.isManualIntake()) {
            detail.setMachineAudit(buildMachineAudit(row));
        } else {
            var intake = new ReviewDetail.MachineAudit();
            intake.setProvider("manual");
            intake.setMatchedLabels(List.of());
            detail.setMachineAudit(intake);
        }
        ReviewDetail.TargetContext context = new ReviewDetail.TargetContext();
        context.setTargetType(targetTypeKey(row.getTargetType()));
        context.setTargetId(row.getTargetId());
        context.setTargetStatus(row.getTargetStatus());
        context.setParentId(row.getParentId());
        detail.setTargetContext(context);
        detail.setHistory(contentAuditLogMapper
                .selectAdminReviewHistory(row.getTargetType(), row.getTargetId())
                .stream().filter(log -> !Objects.equals(log.getAuditSource(), AuditSource.WEB_MANUAL_INTAKE.getCode()))
                .map(this::toHistoryEntry).toList());
        captureWaitingMinutes(detail);
        return detail;
    }

    private ReviewQueueItem toQueueItem(AdminReviewRow row) {
        ReviewQueueItem item = new ReviewQueueItem();
        copyItem(row, item);
        return item;
    }

    private void copyItem(AdminReviewRow row, ReviewQueueItem item) {
        var facts = history.parseMachineFacts(row.getWxDetail());
        var round=reviews.find(row.getTaskId());
        if(round!=null) item.setReview(reviews.projection(round));
        item.setTaskId(row.getTaskId());
        item.setTargetId(row.getTargetId());
        item.setTargetType(targetTypeKey(row.getTargetType()));
        item.setTitle(row.getTitle());
        item.setContentPreview(preview(row.getContent()));
        ReviewQueueItem.Author author = new ReviewQueueItem.Author();
        author.setId(row.getAuthorId());
        author.setNickname(row.getAuthorName());
        author.setAvatarUrl(row.getAvatarUrl());

        author.setAccountStatus(UserStatus.fromCode(row.getAuthorStatus()).name().toLowerCase());
        author.setJoinedAt(row.getAuthorCreatedAt());
        item.setAuthor(author);
        item.setRiskLevel("high");
        item.setRiskScore(facts.riskScore());
        item.setMachineConclusion(history.machineConclusion(facts));
        item.setMatchedLabels(facts.labels());
        item.setSourceType(SOURCE_PRE_PUBLICATION);
        item.setSubmittedAt(row.getSubmittedAt());
        item.setReportCount(valueOrZero(row.getReportCount()));
        item.setAttachmentCount(valueOrZero(row.getAttachmentCount()));
        item.setStatus(round==null?reviewResult(row.getManualResult()):Set.of("approved","rejected").contains(round.getState())?round.getState():"pending");
    }

    private ReviewDetail.MachineAudit buildMachineAudit(AdminReviewRow row) {
        var facts = history.parseMachineFacts(row.getWxDetail());
        ReviewDetail.MachineAudit audit = new ReviewDetail.MachineAudit();
        audit.setTraceId(row.getWxTraceId());
        audit.setProvider("wechat-content-security");
        audit.setSuggest(facts.suggest());
        audit.setRiskScore(facts.riskScore());
        audit.setMatchedLabels(facts.labels());
        return audit;
    }

    private ReviewDetail.HistoryEntry toHistoryEntry(ContentAuditLog log) {
        ReviewDetail.HistoryEntry item = new ReviewDetail.HistoryEntry();
        item.setId(log.getId());
        if(log.getReviewTaskId()!=null) {var r=reviews.find(log.getReviewTaskId());if(r!=null) {item.setTaskId(r.getTaskId().toString());item.setSubmissionVersion(r.getSubmissionVersion());}}

        boolean manual = Objects.equals(log.getAuditSource(), AuditSource.ADMIN_MANUAL.getCode());
        item.setEventType(manual ? "manual-decision" : "machine-audit");
        item.setSource(manual ? "admin" : "wechat-content-security");
        item.setResult(reviewResult(log.getFinalResult()));
        item.setReason(manual ? log.getAdminRemark() : history.machineConclusion(history.parseMachineFacts(log.getWxDetail())));
        item.setOperatorId(log.getAdminUserId());
        item.setCreatedAt(log.getCreatedAt());
        return item;
    }

    private String reviewResult(Integer result) {
        if (Objects.equals(result, AuditStatus.PASS.getCode())) return "approved";
        if (Objects.equals(result, AuditStatus.REJECT.getCode())) return "rejected";
        return "pending";
    }

    private String targetTypeKey(Integer targetType) {
        AuditScene scene = AuditScene.fromCode(targetType);
        return scene == null ? "unknown" : scene.getKey();
    }

    private Integer parseTargetType(String value) {
        if (!StringUtils.hasText(value)) return null;
        for (AuditScene scene : List.of(AuditScene.POST, AuditScene.ACTIVITY, AuditScene.EXAM, AuditScene.COMMENT)) {
            if (scene.getKey().equals(value)) return scene.getCode();
        }
        throw ContractProblemException.badRequest("不支持的审核场景");
    }

    private int normalizePageSize(Integer pageSize) {
        return pageSize == null ? DEFAULT_PAGE_SIZE : Math.min(Math.max(pageSize, 1), MAX_PAGE_SIZE);
    }

    private String preview(String content) {
        if (content == null) return "";
        String normalized = content.replaceAll("\\s+", " ").trim();
        return normalized.length() <= 160 ? normalized : normalized.substring(0, 160) + "...";
    }

    private void captureWaitingMinutes(ReviewQueueItem item) {
        item.setWaitingMinutes(waitingMinutes(item.getSubmittedAt(), item.getStatus()));
    }

    private long waitingMinutes(LocalDateTime submittedAt, String status) {
        if (submittedAt == null || !"pending".equals(status)) {
            return 0L;
        }
        return Math.max(0L, Duration.between(submittedAt, LocalDateTime.now(TimeConfig.BUSINESS_ZONE)).toMinutes());
    }

    private long oldestWaitingMinutes(AdminReviewSummaryRow summary) {
        if (summary == null || summary.getOldestPendingAt() == null) return 0L;
        return Math.max(0L, Duration.between(summary.getOldestPendingAt(), LocalDateTime.now(TimeConfig.BUSINESS_ZONE)).toMinutes());
    }

    private String encodeCursor(AdminReviewRow row, String sort) {
        String raw = sort + "|" + row.getSubmittedAt() + "|" + row.getTaskId();
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    private Cursor decodeCursor(String encoded, String expectedSort) {
        if (!StringUtils.hasText(encoded)) return null;
        try {
            String raw = new String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8);
            String[] parts = raw.split("\\|", -1);
            if (parts.length != 3 || !expectedSort.equals(parts[0])) {
                throw new IllegalArgumentException("cursor mismatch");
            }
            return new Cursor(LocalDateTime.parse(parts[1]), Long.parseLong(parts[2]));
        } catch (IllegalArgumentException | DateTimeParseException e) {
            throw ContractProblemException.badRequest("分页游标无效或与排序不匹配");
        }
    }

    private Long parseId(String value) {
        if (!StringUtils.hasText(value)) return null;
        try {
            return Long.valueOf(value);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private long valueOrZero(Long value) {
        return value == null ? 0L : value;
    }

    private record Cursor(LocalDateTime submittedAt, Long taskId) {
    }

}
