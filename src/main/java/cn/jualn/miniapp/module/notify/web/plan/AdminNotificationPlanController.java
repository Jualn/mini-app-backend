package cn.jualn.miniapp.module.notify.web.plan;

import cn.jualn.miniapp.common.web.HttpResponses;
import org.springframework.http.ResponseEntity;
import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.module.authorization.support.AuthorizationPermissions;
import cn.jualn.miniapp.module.notify.service.plan.AdminNotificationPlanQueries;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/v1/admin/notification-plans")
public class AdminNotificationPlanController {

    private final AdminNotificationPlanQueries notificationPlanService;
    private final AdminNotificationPlanConverter notificationPlanConverter;

    @GetMapping
    public ResponseEntity<AdminNotificationPlanPageResponse> pagePlans(
            @Valid AdminNotificationPlanRequest query) {
        AdminStpUtil.STP_LOGIC.checkPermission(AuthorizationPermissions.NOTICE_READ);
        return HttpResponses.noStore(notificationPlanConverter.pageResponse(
                notificationPlanService.pagePlans(notificationPlanConverter.toQuery(query))));
    }

    @GetMapping("/{id}")
    public ResponseEntity<AdminNotificationPlanItemResponse> getPlan(
            @PathVariable @Positive(message = "通知计划ID必须大于0") Long id) {
        AdminStpUtil.STP_LOGIC.checkPermission(AuthorizationPermissions.NOTICE_READ);
        return HttpResponses.noStore(notificationPlanConverter.itemResponse(notificationPlanService.getPlan(id)));
    }
}
