package cn.jualn.miniapp.module.learningtask.service.access;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.learningtask.service.assignment.LearningTaskResponsibilities;
import org.springframework.stereotype.Component;

@Component
public class CurrentTaskAuthority implements TaskAuthority {
    private final LearningTaskAuthorizationPolicy authorization;
    private final LearningTaskScopePolicy scopes;
    private final LearningTaskResponsibilities responsibilities;

    public CurrentTaskAuthority(LearningTaskAuthorizationPolicy authorization, LearningTaskScopePolicy scopes,
                                LearningTaskResponsibilities responsibilities) {
        this.authorization = authorization;
        this.scopes = scopes;
        this.responsibilities = responsibilities;
    }

    @Override
    public long authorize(TaskAction action, Long taskId, Long owner) {
        return authorization.authorize(action, taskId, owner);
    }

    @Override
    public TaskReadScope readableTasks() {
        long actor = authorization.authorize(TaskAction.READ, null);
        return scopes.readable(actor, false);
    }

    @Override
    public TaskReadScope reviewableTasks() {
        return scopes.readable(authorization.authorize(TaskAction.REVIEW_QUEUE, null), true);
    }

    @Override
    public void creationTarget(long actor, cn.jualn.miniapp.module.authorization.model.UnifiedModels.Target target) {
        scopes.creation(actor, target);
    }

    @Override
    public String audienceVersion(long actor, long task) {
        return scopes.audienceVersion(actor, task);
    }

    @Override
    public void finish(long actor, boolean user) {
        scopes.finish(actor, user);
    }

    @Override
    public void validateReplacement(long actor, cn.jualn.miniapp.module.authorization.model.UnifiedModels.Target target,
                                    long previous, boolean publishing) {
        scopes.replacement(actor, target, previous, publishing);
    }

    @Override
    public void requireOtherReviewer(long actor, long submittedBy, String personId) {
        TaskAuthority.super.requireOtherReviewer(actor, submittedBy, personId);
        if (personId != null && personId.equals(responsibilities.accountPerson(actor)))
            throw new cn.jualn.miniapp.common.exception.ContractProblemException(org.springframework.http.HttpStatus.FORBIDDEN, "/problems/forbidden", "Self review is not allowed");
    }

    @Override
    public void requireIndependentCorrection(long actor, long submittedBy, String personId) {
        requireOtherReviewer(actor, submittedBy, personId);
        scopes.independentCorrection(actor, personId);
    }
}
