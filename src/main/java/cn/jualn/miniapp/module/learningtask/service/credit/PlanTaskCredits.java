package cn.jualn.miniapp.module.learningtask.service.credit;

import cn.jualn.miniapp.module.learningtask.model.CreditSelection;
import cn.jualn.miniapp.module.learningtask.service.access.LearningTaskScopePolicy;
import org.springframework.stereotype.Component;

@Component
public class PlanTaskCredits implements TaskCreditAccess {
    private final cn.jualn.miniapp.module.points.api.LearningCreditAccounting credits;
    private final LearningTaskScopePolicy scopes;

    public PlanTaskCredits(cn.jualn.miniapp.module.points.api.LearningCreditAccounting credits, LearningTaskScopePolicy scopes) {
        this.credits = credits;
        this.scopes = scopes;
    }

    @Override
    public void validateCredit(long actor, Long taskId, cn.jualn.miniapp.module.authorization.model.UnifiedModels.Target taskTarget,
                               CreditSelection credit) {
        String organization = credits.validateSelection(credit.planId(), credit.revisionId(), credit.project());
        scopes.creditUse(actor, taskTarget, organization, false);
    }

    @Override
    public void validateCreditManagement(long actor, cn.jualn.miniapp.module.authorization.model.UnifiedModels.Target taskTarget,
                                         CreditSelection credit, boolean newSelection) {
        String organization = newSelection ? credits.validateSelection(credit.planId(), credit.revisionId(), credit.project())
                : credits.historicalOrganization(credit.planId(), credit.revisionId(), credit.project());
        scopes.creditUse(actor, taskTarget, organization, true);
    }

    @Override
    public void revokeCredit(CreditSelection credit, long assignment, String reason) {
        credits.revoke(credit.planId(), assignment, reason);
    }

    @Override
    public java.util.Map<String, Object> creditEntry(CreditSelection credit, long assignment) {
        return credits.entry(credit.planId(), assignment);
    }

    @Override
    public void creditFact(CreditSelection credit, String person, long task,
                           long assignment, long submission, String review, boolean eligible, boolean extended) {
        credits.update(credit.planId(), credit.revisionId(), person, task, assignment, submission,
                credit.period().from(), credit.period().through(), review, eligible, credit.project(), credit.creditedOn(), extended);
    }

    @Override
    public java.util.Map<String, Object> creditResult(CreditSelection credit, long assignment) {
        return credits.projection(credit.planId(), assignment);
    }
}
