package cn.jualn.miniapp.module.audit.controller.admin;

import cn.jualn.miniapp.common.web.HttpResponses;
import org.springframework.http.ResponseEntity;
import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.module.authorization.support.AuthorizationPermissions;
import cn.jualn.miniapp.module.audit.converter.AdminReviewConverter;
import cn.jualn.miniapp.module.audit.dto.admin.AdminReviewDecisionRequest;
import cn.jualn.miniapp.module.audit.dto.admin.AdminReviewPageQuery;
import cn.jualn.miniapp.module.audit.service.AdminReviewService;
import cn.jualn.miniapp.module.audit.vo.admin.AdminReviewDetailVO;
import cn.jualn.miniapp.module.audit.vo.admin.AdminReviewPageVO;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/v1/admin/reviews")
public class AdminReviewController {
    private final AdminReviewService adminReviewService;
    private final AdminReviewConverter adminReviewConverter;

    @GetMapping
    public ResponseEntity<AdminReviewPageVO> pageReviews(@Valid AdminReviewPageQuery query) {
        AdminStpUtil.STP_LOGIC.checkPermission(AuthorizationPermissions.REVIEW_READ);
        return HttpResponses.noStore(adminReviewConverter.toPageVO(
                adminReviewService.pageReviews(adminReviewConverter.toQueryBO(query))));
    }

    @GetMapping("/{taskId}")
    public ResponseEntity<AdminReviewDetailVO> getReviewDetail(
            @PathVariable @Positive(message = "审核任务ID必须大于0") Long taskId) {
        AdminStpUtil.STP_LOGIC.checkPermission(AuthorizationPermissions.REVIEW_READ);
        return HttpResponses.noStore(adminReviewConverter.toDetailVO(adminReviewService.getReviewDetail(taskId)));
    }

    @PostMapping("/{taskId}/decisions")
    public ResponseEntity<Void> decide(
            @PathVariable @Positive(message = "审核任务ID必须大于0") Long taskId,
            @RequestHeader("Idempotency-Key")
            @Pattern(regexp = "[A-Za-z0-9_-]{16,64}", message = "幂等键格式不合法") String idempotencyKey,
            @Valid @RequestBody AdminReviewDecisionRequest request) {
        AdminStpUtil.STP_LOGIC.checkPermission(AuthorizationPermissions.REVIEW_DECIDE);
        adminReviewService.decide(adminReviewConverter.toDecisionBO(
                taskId, AdminStpUtil.STP_LOGIC.getLoginIdAsLong(), idempotencyKey, request));
        return HttpResponses.noContent();
    }
}
