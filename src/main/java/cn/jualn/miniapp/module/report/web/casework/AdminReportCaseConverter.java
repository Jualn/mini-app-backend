package cn.jualn.miniapp.module.report.web.casework;

import cn.jualn.miniapp.common.time.PlatformTime;
import cn.jualn.miniapp.module.report.model.ReportStatus;
import cn.jualn.miniapp.module.report.service.casework.ReportCaseDetail;
import cn.jualn.miniapp.module.report.service.casework.ReportCaseItem;
import cn.jualn.miniapp.module.report.service.casework.ReportCasePage;
import cn.jualn.miniapp.module.report.service.casework.ReportCaseQuery;
import cn.jualn.miniapp.module.report.service.casework.ResolveReportCommand;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class AdminReportCaseConverter {
    public ResolveReportCommand toCommand(
            Long operatorId,
            String targetType,
            Long targetId,
            AdminReportCaseDecisionRequest request) {
        return ResolveReportCommand.builder()
                .operatorId(operatorId)
                .targetType(targetType)
                .targetId(targetId)
                .decision("violation".equals(request.getDecision())
                        ? ReportStatus.VIOLATION_HANDLED
                        : ReportStatus.NORMAL_HANDLED)
                .contentAction(request.getContentAction())
                .remark(request.getRemark().trim())
                .build();
    }

    public ReportCaseQuery toQuery(AdminReportCasePageRequest query) {
        return ReportCaseQuery.builder()
                .keyword(query.getKeyword())
                .growthType(query.getGrowthType())
                .growthOrganizationId(query.getGrowthOrganizationId())
                .status(query.getStatus())
                .targetType(query.getTargetType())
                .reason(query.getReason())
                .cursor(query.getCursor())
                .pageSize(query.getPageSize())
                .build();
    }

    public ReportCasePageResponse toPage(ReportCasePage page) {
        return ReportCasePageResponse.builder()
                .items(page.getItems().stream().map(this::toItem).toList())
                .summary(ReportCasePageResponse.Summary.builder()
                        .pendingCases(page.getSummary().getPendingCases())
                        .urgentCases(page.getSummary().getUrgentCases())
                        .reportsToday(page.getSummary().getReportsToday())
                        .completedToday(page.getSummary().getCompletedToday())
                        .build())
                .hasMore(page.getHasMore())
                .nextCursor(page.getNextCursor())
                .pageSize(page.getPageSize())
                .build();
    }

    public ReportCaseDetailResponse toDetail(ReportCaseDetail detail) {
        ReportCaseDetailResponse response = new ReportCaseDetailResponse();
        copyItem(detail.item(), response);
        response.setResolutions(detail.resolutions().stream().map(entry ->
                new ReportCaseDetailResponse.Resolution(entry.id(), entry.operatorId(),
                        PlatformTime.toApi(entry.resolvedAt()), entry.decision(), entry.contentAction(),
                        entry.outcome(), entry.remark(), entry.reportIds())).toList());
        response.setContent(detail.content());
        response.setGrowthMedia(detail.growthMedia());
        var author = detail.author();
        response.setAuthor(new ReportCaseDetailResponse.Author(author.nickname(), author.avatarText(),
                author.statusLabel(), author.joinedAt(), author.publishedCount(), author.rejectedCount()));
        response.setEvidence(detail.evidence().stream().map(entry ->
                new ReportCaseDetailResponse.Evidence(entry.reportId().toString(), entry.reporterName(),
                        entry.reporterId().toString(), entry.reason(), entry.remark(), entry.createdAt())).toList());
        response.setContext(detail.context().stream().map(entry ->
                new ReportCaseDetailResponse.ContextItem(entry.label(), entry.value())).toList());
        response.setRelatedAudit(relatedAudit(detail));
        return response;
    }

    private ReportCaseItemResponse toItem(ReportCaseItem item) {
        ReportCaseItemResponse response = new ReportCaseItemResponse();
        copyItem(item, response);
        return response;
    }

    private void copyItem(ReportCaseItem item, ReportCaseItemResponse response) {
        response.setGrowthRecord(item.getGrowthRecord());
        response.setCaseId(item.getTargetType() + ":" + item.getTargetId());
        response.setTargetId(item.getTargetId().toString());
        response.setTargetType(item.getTargetType());
        response.setTitle(item.getTitle());
        response.setContentPreview(item.getContentPreview());
        response.setAuthorName(item.getAuthorName());
        response.setAuthorId(item.getAuthorId() == null ? "" : item.getAuthorId().toString());
        response.setReportCount(item.getReportCount());
        response.setReasons(item.getReasons().stream().map(this::reasonGroup).toList());
        response.setRiskLevel(item.getRiskLevel());
        response.setStatus(item.getStatus());
        response.setFirstReportedAt(item.getFirstReportedAt());
        response.setLastReportedAt(item.getLastReportedAt());
        response.setWaitingMinutes(item.getWaitingMinutes());
        response.setPreviousAuditLabel(previousAuditLabel(item));
    }

    private ReportCaseItemResponse.ReasonGroup reasonGroup(ReportCaseItem.ReasonGroup group) {
        var response = new ReportCaseItemResponse.ReasonGroup();
        response.setCode(switch (group.reason()) {
            case ILLEGAL -> "illegal";
            case PORNOGRAPHIC -> "porn";
            case ADVERTISEMENT -> "advertising";
            case FALSE_INFO -> "false-info";
            case OTHER -> "other";
        });
        response.setLabel(group.reason().getDesc());
        response.setCount(group.count());
        return response;
    }

    private String previousAuditLabel(ReportCaseItem item) {
        if ("pending".equals(item.getStatus())) return "尚未形成举报结论";
        String conclusion = "violation".equals(item.getStatus()) ? "最近结论：内容违规" : "最近结论：内容正常";
        return item.getHandleRemark() == null || item.getHandleRemark().isBlank()
                ? conclusion : conclusion + " · " + item.getHandleRemark();
    }

    private List<ReportCaseDetailResponse.AuditItem> relatedAudit(ReportCaseDetail detail) {
        var handling = detail.previousHandling();
        if (handling == null) return List.of();
        String remark = detail.item().getHandleRemark();
        boolean violation = "violation".equals(detail.item().getStatus());
        String title = violation ? "举报案件结论：内容违规" : "举报案件结论：内容正常";
        String actor = "管理员 #" + handling.handlerId();
        String description = actor + " · " + (remark == null ? "未填写备注" : remark);
        // Keep both compatibility fields within 512 code points without shortening the evidence.
        if (description.codePointCount(0, description.length()) > 512) {
            title += " · " + actor;
            description = remark;
        }
        return List.of(new ReportCaseDetailResponse.AuditItem(title, description,
                handling.handledAt(), violation ? "danger" : "success"));
    }
}
