package cn.jualn.miniapp.module.learningtask.service.credit;

import cn.jualn.miniapp.module.learningtask.service.access.LearningTaskAuthorizationPolicy;
import cn.jualn.miniapp.module.learningtask.service.access.LearningTaskScopePolicy;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAction;
import cn.jualn.miniapp.module.points.api.LearningCreditAccounting.OptionsPage;
import cn.jualn.miniapp.module.points.api.LearningCreditAccounting;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@org.springframework.stereotype.Service
@RequiredArgsConstructor
public class LearningCreditOptions {
    private final LearningTaskAuthorizationPolicy authorization;
    private final LearningTaskScopePolicy scopes;
    private final LearningCreditAccounting credits;

    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public OptionsPage options(String organizationId, int limit, String cursor) {
        long actor = authorization.authorize(TaskAction.PUBLISH, null);
        scopes.creditUse(actor, new cn.jualn.miniapp.module.authorization.model.UnifiedModels.Target(
                "ORGANIZATION", null, organizationId), organizationId, false);
        return credits.options(actor, organizationId, limit, cursor);
    }
}
