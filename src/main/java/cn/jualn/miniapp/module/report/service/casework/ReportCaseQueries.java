package cn.jualn.miniapp.module.report.service.casework;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.pagination.AdminIdCursorCodec;
import cn.jualn.miniapp.common.pagination.QueryBoundCursor;
import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.content.model.AdminContentType;
import cn.jualn.miniapp.module.content.model.ManagementTarget;
import cn.jualn.miniapp.module.content.service.query.AdminContentDetails;
import cn.jualn.miniapp.module.content.service.target.GrowthManagementTargets;
import cn.jualn.miniapp.module.post.service.growth.GrowthProblems;
import cn.jualn.miniapp.module.post.service.growth.GrowthProblems.SourceFailure;
import cn.jualn.miniapp.module.post.service.growth.GrowthRecordAccess;
import cn.jualn.miniapp.module.report.mapper.AdminReportCaseRow;
import cn.jualn.miniapp.module.report.mapper.AdminReportCaseSummaryRow;
import cn.jualn.miniapp.module.report.mapper.ReportMapper;
import cn.jualn.miniapp.module.report.model.ReportReason;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;

@Service
@RequiredArgsConstructor
public class ReportCaseQueries {
    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 50;
    private static final String SORT = "latest";

    private final CurrentAuthorization authorization;
    private final GrowthManagementTargets growth;
    private final GrowthRecordAccess growthAccess;
    private final ReportMapper reportMapper;
    private final ReportResolutionFacts facts;
    private final AdminContentDetails contentDetails;

    public ReportCasePage pageCases(ReportCaseQuery query) {
        try {
            return readPage(query);
        } catch (DataAccessException | TransactionException failure) {
            throw ContractProblemException.serviceUnavailable("举报案件暂时无法查询", failure);
        } catch (ContractProblemException failure) {
            if (!"/problems/growth-source-unavailable".equals(failure.getType())) throw failure;
            throw ContractProblemException.serviceUnavailable("举报案件归属暂时无法核验", failure);
        }
    }

    private ReportCasePage readPage(ReportCaseQuery query) {
        boolean growthQuery = query != null
                && GrowthRecordAccess.growthFilter(query.getGrowthType(), query.getGrowthOrganizationId());
        long actor = AdminStpUtil.STP_LOGIC.getLoginIdAsLong();
        List<String> growthOrgs = growthQuery
                ? growthAccess.organizations(actor, "REPORT_HANDLE", "report:read") : List.of();
        if (growthQuery && (growthOrgs.isEmpty()
                || query.getGrowthOrganizationId() != null && !growthOrgs.contains(query.getGrowthOrganizationId()))) {
            throw ContractProblemException.notFound("举报案件不存在");
        }
        if (!growthQuery) {
            authorization.requireWork(actor, "REPORT_HANDLE", "REPORT", "report:read");
        }

        ReportCaseQuery actual = query == null ? ReportCaseQuery.builder().build() : query;
        int pageSize = normalizePageSize(actual.getPageSize());
        // Hash the original filters, including nulls, before trimming the SQL keyword.
        String cursorContext = SORT + ":" + QueryBoundCursor.fingerprint(Arrays.asList(actor,
                actual.getKeyword(), actual.getStatus(), actual.getTargetType(), actual.getReason(),
                actual.getGrowthType(), actual.getGrowthOrganizationId()));
        Long cursorId = AdminIdCursorCodec.decode(actual.getCursor(), cursorContext);
        String keyword = trimToNull(actual.getKeyword());
        List<AdminReportCaseRow> rows = growthQuery
                ? reportMapper.selectGrowthCasePage(keyword, actual.getStatus(), actual.getTargetType(),
                        actual.getReason(), cursorId, pageSize + 1, actual.getGrowthType(),
                        actual.getGrowthOrganizationId(), growthOrgs)
                : reportMapper.selectAdminCasePage(keyword, actual.getStatus(), actual.getTargetType(),
                        actual.getReason(), cursorId, pageSize + 1);
        boolean hasMore = rows.size() > pageSize;
        if (hasMore) {
            rows = rows.subList(0, pageSize);
        }
        var items = rows.stream().map(this::toItem).toList();
        if (growthQuery && !rows.isEmpty()) {
            attachGrowthLinks(rows, items, growthOrgs, actual);
        }
        // Scope is shared with the page; ordinary filters and pagination do not redefine the overview.
        AdminReportCaseSummaryRow summary = growthQuery
                ? reportMapper.selectGrowthCaseSummary(actual.getGrowthType(), actual.getGrowthOrganizationId(), growthOrgs)
                : reportMapper.selectAdminCaseSummary();
        if (summary == null || summary.getPendingCases() == null || summary.getUrgentCases() == null
                || summary.getReportsToday() == null || summary.getCompletedToday() == null) {
            throw ContractProblemException.serviceUnavailable("举报案件统计暂不可用");
        }
        return ReportCasePage.builder()
                .items(items)
                .summary(ReportCasePage.Summary.builder()
                        .pendingCases(summary.getPendingCases())
                        .urgentCases(summary.getUrgentCases())
                        .reportsToday(summary.getReportsToday())
                        .completedToday(summary.getCompletedToday())
                        .build())
                .hasMore(hasMore)
                .nextCursor(!hasMore || rows.isEmpty()
                        ? null
                        : AdminIdCursorCodec.encode(cursorContext, rows.get(rows.size() - 1).getLatestReportId()))
                .pageSize(pageSize)
                .build();
    }

    private void attachGrowthLinks(List<AdminReportCaseRow> rows, List<ReportCaseItem> items,
                                   List<String> growthOrgs, ReportCaseQuery query) {
        var locations = growth.locations(rows.stream()
                .map(row -> new ManagementTarget.Reference(row.getTargetType(), row.getTargetId())).toList());
        for (var item : items) {
            var link = locations.get(item.getTargetType() + ":" + item.getTargetId()).growth();
            if (link == null || !growthOrgs.contains(link.organizationId())
                    || query.getGrowthOrganizationId() != null && !query.getGrowthOrganizationId().equals(link.organizationId())
                    || !"ALL".equals(query.getGrowthType()) && !query.getGrowthType().equals(link.recordType())) {
                throw GrowthProblems.source(SourceFailure.REPORT_LINK_MISMATCH);
            }
            item.setGrowthRecord(link);
        }
    }

    public ReportCaseDetail getCaseDetail(String targetType, Long targetId) {
        long actor = AdminStpUtil.STP_LOGIC.getLoginIdAsLong();
        if (!growth.require(targetType, targetId, actor, "REPORT_HANDLE", "report:read")) {
            authorization.requireWork(actor, "REPORT_HANDLE", "REPORT", "report:read");
        }
        AdminReportCaseRow row = reportMapper.selectAdminCase(targetType, targetId);
        if (row == null) {
            throw ContractProblemException.notFound("举报案件不存在");
        }
        var content = contentDetails.getContentDetailForReport(AdminContentType.fromCode(targetType), targetId);
        ReportCaseItem item = toItem(row);
        item.setGrowthRecord(content.getGrowthRecord());
        var author = new ReportCaseDetail.Author(content.getAuthorName(), content.getAuthor().getAvatarText(),
                content.getAuthor().getStatusLabel(), content.getAuthor().getJoinedAt());
        var evidence = reportMapper.selectAdminCaseEvidence(targetType, targetId).stream()
                .map(entry -> new ReportCaseDetail.Evidence(entry.getReportId(), entry.getReporterName(),
                        entry.getReporterId(), entry.getReason(), entry.getRemark(), entry.getCreatedAt()))
                .toList();
        var context = content.getContext().stream()
                .map(entry -> new ReportCaseDetail.ContextItem(entry.getLabel(), entry.getValue())).toList();
        return new ReportCaseDetail(item, content.getContent(), content.getGrowthMedia(), author, evidence, context,
                facts.history(targetType, targetId), previousHandling(row));
    }

    private ReportCaseDetail.PreviousHandling previousHandling(AdminReportCaseRow row) {
        if (row.getHandledAt() == null || row.getHandlerId() == null || "pending".equals(row.getStatus())) {
            return null;
        }
        return new ReportCaseDetail.PreviousHandling(row.getHandlerId(), row.getHandledAt());
    }

    private ReportCaseItem toItem(AdminReportCaseRow row) {
        ReportCaseItem item = new ReportCaseItem();
        item.setTargetId(row.getTargetId());
        item.setTargetType(row.getTargetType());
        item.setTitle(row.getTitle());
        item.setContentPreview(row.getContentPreview());
        item.setAuthorName(row.getAuthorName());
        item.setAuthorId(row.getAuthorId());
        item.setReportCount(value(row.getReportCount()));
        item.setReasons(reasonGroups(row));
        item.setRiskLevel(riskLevel(row));
        item.setStatus(row.getStatus());
        item.setFirstReportedAt(row.getFirstReportedAt());
        item.setLastReportedAt(row.getLastReportedAt());
        item.setWaitingMinutes("pending".equals(row.getStatus())
                ? Math.max(0, Duration.between(row.getFirstReportedAt(), LocalDateTime.now(TimeConfig.BUSINESS_ZONE)).toMinutes())
                : 0L);
        item.setHandleRemark(row.getHandleRemark());
        return item;
    }

    private List<ReportCaseItem.ReasonGroup> reasonGroups(AdminReportCaseRow row) {
        List<ReportCaseItem.ReasonGroup> groups = new ArrayList<>();
        addReason(groups, ReportReason.ILLEGAL, row.getIllegalCount());
        addReason(groups, ReportReason.PORNOGRAPHIC, row.getPornCount());
        addReason(groups, ReportReason.ADVERTISEMENT, row.getAdvertisingCount());
        addReason(groups, ReportReason.FALSE_INFO, row.getFalseInfoCount());
        addReason(groups, ReportReason.OTHER, row.getOtherCount());
        return groups;
    }

    private void addReason(List<ReportCaseItem.ReasonGroup> groups, ReportReason reason, Long count) {
        if (value(count) != 0) {
            groups.add(new ReportCaseItem.ReasonGroup(reason, count));
        }
    }

    private String riskLevel(AdminReportCaseRow row) {
        long count = value(row.getReportCount());
        if (count >= 4) return "urgent";
        if (count >= 3 || value(row.getIllegalCount()) > 0 || value(row.getPornCount()) > 0) return "high";
        return count >= 2 ? "medium" : "low";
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
