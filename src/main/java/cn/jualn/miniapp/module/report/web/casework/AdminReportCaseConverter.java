package cn.jualn.miniapp.module.report.web.casework;

import cn.jualn.miniapp.module.report.service.casework.ReportCaseDetail;
import cn.jualn.miniapp.module.report.service.casework.ResolveReportCommand;
import cn.jualn.miniapp.module.report.service.casework.ReportCaseItem;
import cn.jualn.miniapp.module.report.service.casework.ReportCasePage;
import cn.jualn.miniapp.module.report.service.casework.ReportCaseQuery;
import cn.jualn.miniapp.module.report.enums.ReportStatus;
import org.springframework.beans.BeanUtils;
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
                .contentAction(request.getContentAction()).remark(request.getRemark().trim())
                .build();
    }

    public ReportCaseQuery toQuery(AdminReportCasePageRequest query) {
        return ReportCaseQuery.builder()
                .keyword(query.getKeyword()).growthType(query.getGrowthType()).growthOrganizationId(query.getGrowthOrganizationId())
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
        ReportCaseDetailResponse vo = new ReportCaseDetailResponse();
        copyItem(detail, vo);
        vo.setResolutions(detail.getResolutions());
        vo.setContent(detail.getContent());vo.setGrowthMedia(detail.getGrowthMedia());
        ReportCaseDetailResponse.Author author = new ReportCaseDetailResponse.Author();
        BeanUtils.copyProperties(detail.getAuthor(), author);
        vo.setAuthor(author);
        vo.setEvidence(detail.getEvidence().stream().map(item -> {
            ReportCaseDetailResponse.Evidence target = new ReportCaseDetailResponse.Evidence();
            BeanUtils.copyProperties(item, target);
            return target;
        }).toList());
        vo.setContext(detail.getContext().stream().map(item -> {
            ReportCaseDetailResponse.ContextItem target = new ReportCaseDetailResponse.ContextItem();
            BeanUtils.copyProperties(item, target);
            return target;
        }).toList());
        vo.setRelatedAudit(detail.getRelatedAudit().stream().map(item -> {
            ReportCaseDetailResponse.AuditItem target = new ReportCaseDetailResponse.AuditItem();
            BeanUtils.copyProperties(item, target);
            return target;
        }).toList());
        return vo;
    }

    private ReportCaseItemResponse toItem(ReportCaseItem item) {
        ReportCaseItemResponse vo = new ReportCaseItemResponse();
        copyItem(item, vo);
        return vo;
    }

    private void copyItem(ReportCaseItem item, ReportCaseItemResponse vo) {
        BeanUtils.copyProperties(item, vo, "reasons", "latestReportId");
        vo.setReasons(item.getReasons().stream().map(reason -> {
            ReportCaseItemResponse.ReasonGroup target = new ReportCaseItemResponse.ReasonGroup();
            BeanUtils.copyProperties(reason, target);
            return target;
        }).toList());
    }
}
