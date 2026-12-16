package cn.jualn.miniapp.module.report.service.casework;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.pagination.AdminIdCursorCodec;
import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.content.service.query.AdminContentDetail;
import cn.jualn.miniapp.module.content.model.AdminContentType;
import cn.jualn.miniapp.module.content.service.query.AdminContentDetails;
import cn.jualn.miniapp.module.content.service.target.GrowthManagementTargets;
import cn.jualn.miniapp.module.post.service.growth.GrowthRecordAccess;
import cn.jualn.miniapp.module.report.mapper.AdminReportCaseRow;
import cn.jualn.miniapp.module.report.mapper.AdminReportCaseSummaryRow;
import cn.jualn.miniapp.module.report.mapper.AdminReportEvidenceRow;
import cn.jualn.miniapp.module.report.mapper.ReportMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ReportCaseQueries {
    private final CurrentAuthorization authorization;
    private final GrowthManagementTargets growth;
    private final GrowthRecordAccess growthAccess;
    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 50;
    private static final String SORT = "latest";

    private final ReportMapper reportMapper;
    private final ReportResolutionFacts facts;
    private final AdminContentDetails contentDetails;

    public ReportCasePage pageCases(ReportCaseQuery query) {
        boolean growthQuery=query!=null && GrowthRecordAccess.growthFilter(query.getGrowthType(),query.getGrowthOrganizationId());
        long actor=AdminStpUtil.STP_LOGIC.getLoginIdAsLong();var growthOrgs=growthQuery?growthAccess.organizations(actor,"REPORT_HANDLE","report:read"):List.<String>of();
        if(growthQuery && (growthOrgs.isEmpty() || query.getGrowthOrganizationId()!=null && !growthOrgs.contains(query.getGrowthOrganizationId())))throw cn.jualn.miniapp.module.post.service.growth.GrowthProblems.missing();
        if(!growthQuery)authorization.require(actor, "REPORT","report:read");

        ReportCaseQuery actual = query == null ? ReportCaseQuery.builder().build() : query;
        int pageSize = normalizePageSize(actual.getPageSize());
        String cursorContext=SORT+":"+cn.jualn.miniapp.common.pagination.QueryBoundCursor.fingerprint(java.util.Arrays.asList(actor,actual.getKeyword(),actual.getStatus(),actual.getTargetType(),actual.getReason(),actual.getGrowthType(),actual.getGrowthOrganizationId()));
        Long cursorId = AdminIdCursorCodec.decode(actual.getCursor(), cursorContext);
        List<AdminReportCaseRow> rows = growthQuery?reportMapper.selectGrowthCasePage(trimToNull(actual.getKeyword()),actual.getStatus(),actual.getTargetType(),actual.getReason(),cursorId,pageSize+1,actual.getGrowthType(),actual.getGrowthOrganizationId(),growthOrgs):reportMapper.selectAdminCasePage(
                trimToNull(actual.getKeyword()),
                actual.getStatus(),
                actual.getTargetType(),
                actual.getReason(),
                cursorId,
                pageSize + 1);
        boolean hasMore = rows.size() > pageSize;
        if (hasMore) {
            rows = rows.subList(0, pageSize);
        }
        // The ordinary query already excludes growth records. Only the scoped list needs links.
        var items = rows.stream().map(this::toItem).toList();
        if (growthQuery && !rows.isEmpty()) {
            var locations = growth.locations(rows.stream().map(row ->
                    new cn.jualn.miniapp.module.content.model.ManagementTarget.Reference(
                            row.getTargetType(), row.getTargetId())).toList());
            for (var item : items) {
                var link = locations.get(item.getTargetType() + ":" + item.getTargetId()).growth();
                if (link == null || !growthOrgs.contains(link.organizationId()))
                    throw cn.jualn.miniapp.module.post.service.growth.GrowthProblems.missing();
                item.setGrowthRecord(link);
            }
        }
        AdminReportCaseSummaryRow summary = reportMapper.selectAdminCaseSummary();
        return ReportCasePage.builder()
                .items(items)
                .summary(ReportCasePage.Summary.builder()
                        .pendingCases(value(summary == null ? null : summary.getPendingCases()))
                        .urgentCases(value(summary == null ? null : summary.getUrgentCases()))
                        .reportsToday(value(summary == null ? null : summary.getReportsToday()))
                        .completedToday(value(summary == null ? null : summary.getCompletedToday()))
                        .build())
                .hasMore(hasMore)
                .nextCursor(!hasMore || rows.isEmpty()
                        ? null
                        : AdminIdCursorCodec.encode(cursorContext, rows.get(rows.size() - 1).getLatestReportId()))
                .pageSize(pageSize)
                .build();
    }


    public ReportCaseDetail getCaseDetail(String targetType, Long targetId) {
        if(!growth.require(targetType,targetId,AdminStpUtil.STP_LOGIC.getLoginIdAsLong(),"REPORT_HANDLE","report:read"))authorization.require(AdminStpUtil.STP_LOGIC.getLoginIdAsLong(), "REPORT","report:read");

        AdminReportCaseRow row = reportMapper.selectAdminCase(targetType, targetId);
        if (row == null) {
            throw ContractProblemException.notFound("举报案件不存在");
        }
        AdminContentType contentType = AdminContentType.fromCode(targetType);
        AdminContentDetail content = contentDetails.getContentDetailForReport(contentType, targetId);
        ReportCaseDetail detail = new ReportCaseDetail();
        BeanUtils.copyProperties(toItem(row), detail);
        detail.setGrowthRecord(content.getGrowthRecord());
        detail.setContent(content.getContent());detail.setGrowthMedia(content.getGrowthMedia());

        ReportCaseDetail.Author author = new ReportCaseDetail.Author();
        author.setNickname(content.getAuthorName());
        author.setAvatarText(content.getAuthor().getAvatarText());
        author.setStatusLabel(content.getAuthor().getStatusLabel());
        author.setJoinedAt(content.getAuthor().getJoinedAt());
        author.setPublishedCount(content.getAuthor().getPublishedCount());
        author.setRejectedCount(content.getAuthor().getViolationCount());
        detail.setAuthor(author);

        detail.setEvidence(reportMapper.selectAdminCaseEvidence(targetType, targetId).stream()
                .map(this::toEvidence)
                .toList());
        detail.setContext(content.getContext().stream().map(item -> {
            ReportCaseDetail.ContextItem target = new ReportCaseDetail.ContextItem();
            target.setLabel(item.getLabel());
            target.setValue(item.getValue());
            return target;
        }).toList());
        detail.setResolutions(facts.history(targetType,targetId));
        detail.setRelatedAudit(buildAudit(row));
        return detail;
    }

    private List<ReportCaseDetail.AuditItem> buildAudit(AdminReportCaseRow row) {
        if (row.getHandledAt() == null || row.getHandlerId() == null || "pending".equals(row.getStatus())) {
            return List.of();
        }
        ReportCaseDetail.AuditItem item = new ReportCaseDetail.AuditItem();
        boolean violation = "violation".equals(row.getStatus());
        item.setTitle(violation ? "举报案件结论：内容违规" : "举报案件结论：内容正常");
        item.setDetail("管理员 #" + row.getHandlerId() + " · "
                + (row.getHandleRemark() == null ? "未填写备注" : row.getHandleRemark()));
        item.setCreatedAt(row.getHandledAt());
        item.setTone(violation ? "danger" : "success");
        return List.of(item);
    }

    private ReportCaseItem toItem(AdminReportCaseRow row) {
        ReportCaseItem item = new ReportCaseItem();
        item.setLatestReportId(row.getLatestReportId());
        item.setCaseId(row.getTargetType() + ":" + row.getTargetId());
        item.setTargetId(row.getTargetId().toString());
        item.setTargetType(row.getTargetType());
        item.setTitle(row.getTitle());
        item.setContentPreview(row.getContentPreview());
        item.setAuthorName(row.getAuthorName());
        item.setAuthorId(row.getAuthorId() == null ? "" : row.getAuthorId().toString());
        item.setReportCount(value(row.getReportCount()));
        item.setReasons(reasonGroups(row));
        item.setRiskLevel(riskLevel(row));
        item.setStatus(row.getStatus());
        item.setFirstReportedAt(row.getFirstReportedAt());
        item.setLastReportedAt(row.getLastReportedAt());
        item.setWaitingMinutes("pending".equals(row.getStatus())
                ? Math.max(0, Duration.between(row.getFirstReportedAt(), LocalDateTime.now(TimeConfig.BUSINESS_ZONE)).toMinutes())
                : 0L);
        item.setPreviousAuditLabel(previousAuditLabel(row));
        return item;
    }

    private List<ReportCaseItem.ReasonGroup> reasonGroups(AdminReportCaseRow row) {
        List<ReportCaseItem.ReasonGroup> groups = new ArrayList<>();
        addReason(groups, "illegal", "违规违法", row.getIllegalCount());
        addReason(groups, "porn", "色情低俗", row.getPornCount());
        addReason(groups, "advertising", "广告骚扰", row.getAdvertisingCount());
        addReason(groups, "false-info", "虚假信息", row.getFalseInfoCount());
        addReason(groups, "other", "其他", row.getOtherCount());
        return groups;
    }

    private void addReason(List<ReportCaseItem.ReasonGroup> groups, String code, String label, Long count) {
        if (value(count) == 0) {
            return;
        }
        ReportCaseItem.ReasonGroup group = new ReportCaseItem.ReasonGroup();
        group.setCode(code);
        group.setLabel(label);
        group.setCount(count);
        groups.add(group);
    }

    private String riskLevel(AdminReportCaseRow row) {
        long count = value(row.getReportCount());
        if (count >= 4) return "urgent";
        if (count >= 3 || value(row.getIllegalCount()) > 0 || value(row.getPornCount()) > 0) return "high";
        return count >= 2 ? "medium" : "low";
    }

    private String previousAuditLabel(AdminReportCaseRow row) {
        if ("pending".equals(row.getStatus())) return "尚未形成举报结论";
        String conclusion = "violation".equals(row.getStatus()) ? "最近结论：内容违规" : "最近结论：内容正常";
        return row.getHandleRemark() == null || row.getHandleRemark().isBlank()
                ? conclusion
                : conclusion + " · " + row.getHandleRemark();
    }

    private ReportCaseDetail.Evidence toEvidence(AdminReportEvidenceRow row) {
        ReportCaseDetail.Evidence evidence = new ReportCaseDetail.Evidence();
        evidence.setReportId(row.getReportId().toString());
        evidence.setReporterName(row.getReporterName());
        evidence.setReporterId(row.getReporterId().toString());
        evidence.setReason(row.getReason());
        evidence.setRemark(row.getRemark());
        evidence.setCreatedAt(row.getCreatedAt());
        return evidence;
    }

    private int normalizePageSize(Integer pageSize) {
        if (pageSize == null || pageSize < 1) return DEFAULT_PAGE_SIZE;
        return Math.min(pageSize, MAX_PAGE_SIZE);
    }

    private long value(Long number) {
        return number == null ? 0L : number;
    }

    private String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
