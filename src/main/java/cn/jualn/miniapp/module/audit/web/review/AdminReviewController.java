package cn.jualn.miniapp.module.audit.web.review;

import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.common.web.HttpResponses;
import cn.jualn.miniapp.module.audit.service.review.AdminReviewDecisions;
import cn.jualn.miniapp.module.audit.service.review.AdminReviewQueries;
import cn.jualn.miniapp.module.authorization.support.AuthorizationPermissions;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/v1/admin/reviews")
public class AdminReviewController {
    private final AdminReviewQueries queries;
    private final AdminReviewDecisions decisions;
    private final AdminReviewConverter adminReviewConverter;

    @GetMapping
    public ResponseEntity<AdminReviewPageResponse> pageReviews(@Valid ReviewQueueRequest query) {
        AdminStpUtil.STP_LOGIC.checkPermission(AuthorizationPermissions.REVIEW_READ);
        return HttpResponses.noStore(adminReviewConverter.toPageResponse(
                queries.pageReviews(adminReviewConverter.toQuery(query))));
    }

    @GetMapping("/{taskId}")
    public ResponseEntity<AdminReviewDetailResponse> getReviewDetail(
            @PathVariable @Positive(message = "审核任务ID必须大于0") Long taskId) {
        AdminStpUtil.STP_LOGIC.checkPermission(AuthorizationPermissions.REVIEW_READ);
        return HttpResponses.noStore(adminReviewConverter.toDetailResponse(queries.getReviewDetail(taskId)));
    }

    @PostMapping("/{taskId}/decisions")
    public ResponseEntity<Void> decide(
            @PathVariable @Positive(message = "审核任务ID必须大于0") Long taskId,
            @RequestHeader("Idempotency-Key")
            @Pattern(regexp = "[A-Za-z0-9_-]{16,64}", message = "幂等键格式不合法") String idempotencyKey,
            @Valid @RequestBody AdminReviewDecisionRequest request) {
        AdminStpUtil.STP_LOGIC.checkPermission(AuthorizationPermissions.REVIEW_DECIDE);
        decisions.decide(adminReviewConverter.toCommand(
                taskId, AdminStpUtil.STP_LOGIC.getLoginIdAsLong(), idempotencyKey, request));
        return HttpResponses.noContent();
    }
}
