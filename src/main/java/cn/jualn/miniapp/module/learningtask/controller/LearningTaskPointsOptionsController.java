package cn.jualn.miniapp.module.learningtask.controller;

import cn.jualn.miniapp.module.learningtask.bo.LearningTaskBO.Action;
import cn.jualn.miniapp.module.learningtask.service.LearningTaskAuthorizationPolicy;
import cn.jualn.miniapp.module.learningtask.service.LearningTaskScopePolicy;
import cn.jualn.miniapp.module.points.service.hours.PointsLearningCredits;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
class LearningTaskPointsOptionsController {
    private final LearningTaskAuthorizationPolicy authorization;
    private final LearningTaskScopePolicy scopes;
    private final PointsLearningCredits credits;

    @GetMapping("/v1/admin/learning-tasks/points-options")
    @Transactional(isolation = Isolation.REPEATABLE_READ)
    ResponseEntity<?> options(@RequestParam String organizationId, @RequestParam(defaultValue = "50") int limit,
                              @RequestParam(required = false) String cursor) {
        long actor = authorization.authorize(Action.PUBLISH, null);
        scopes.creditUse(actor, new cn.jualn.miniapp.module.authorization.model.UnifiedModels.Target(
                "ORGANIZATION", null, organizationId), organizationId, false);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(credits.options(actor, organizationId, limit, cursor));
    }
}
