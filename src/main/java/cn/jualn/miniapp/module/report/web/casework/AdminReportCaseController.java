package cn.jualn.miniapp.module.report.web.casework;

import cn.jualn.miniapp.common.web.HttpResponses;
import org.springframework.http.ResponseEntity;
import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.module.authorization.support.AuthorizationPermissions;
import cn.jualn.miniapp.module.report.service.casework.ReportCaseQueries;
import cn.jualn.miniapp.module.report.service.casework.ReportCaseDecisions;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/v1/admin/report-cases")
public class AdminReportCaseController {
    private final ReportCaseQueries queries;
    private final ReportCaseDecisions decisions;
    private final AdminReportCaseConverter adminReportCaseConverter;

    @GetMapping
    public ResponseEntity<ReportCasePageResponse> pageCases(@Valid AdminReportCasePageRequest query) {
        AdminStpUtil.STP_LOGIC.checkPermission(AuthorizationPermissions.REPORT_READ);
        return HttpResponses.noStore(adminReportCaseConverter.toPage(
                queries.pageCases(adminReportCaseConverter.toQuery(query))));
    }

    @GetMapping("/{targetType}/{targetId}")
    public ResponseEntity<ReportCaseDetailResponse> getCaseDetail(
            @PathVariable @Pattern(regexp = "post|comment", message = "举报目标类型不合法") String targetType,
            @PathVariable @Positive(message = "举报目标ID必须大于0") Long targetId) {
        AdminStpUtil.STP_LOGIC.checkPermission(AuthorizationPermissions.REPORT_READ);
        return HttpResponses.noStore(adminReportCaseConverter.toDetail(
                queries.getCaseDetail(targetType, targetId)));
    }

    @PostMapping("/{targetType}/{targetId}/decision")
    public ResponseEntity<Void> resolveCase(
            @PathVariable @Pattern(regexp = "post|comment", message = "举报目标类型不合法") String targetType,
            @PathVariable @Positive(message = "举报目标ID必须大于0") Long targetId,
            @Valid @RequestBody AdminReportCaseDecisionRequest request) {
        AdminStpUtil.STP_LOGIC.checkPermission(AuthorizationPermissions.REPORT_HANDLE);
        decisions.resolveCase(adminReportCaseConverter.toCommand(
                AdminStpUtil.STP_LOGIC.getLoginIdAsLong(), targetType, targetId, request));
        return HttpResponses.noContent();
    }
}
