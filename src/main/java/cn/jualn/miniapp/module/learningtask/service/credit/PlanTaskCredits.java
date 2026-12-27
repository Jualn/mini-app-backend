package cn.jualn.miniapp.module.learningtask.service.credit;

import cn.jualn.miniapp.module.learningtask.model.CreditSelection;
import cn.jualn.miniapp.module.learningtask.service.access.LearningTaskScopePolicy;
import cn.jualn.miniapp.module.points.api.LearningCreditAccounting.CreditEntry;
import cn.jualn.miniapp.module.points.api.LearningCreditAccounting.CreditProjection;
import cn.jualn.miniapp.module.points.api.LearningCreditAccounting.CreditUpdate;
import cn.jualn.miniapp.module.points.api.LearningCreditAccounting;
import org.springframework.stereotype.Component;

@Component
public class PlanTaskCredits implements TaskCreditAccess {
    private final LearningCreditAccounting credits;
    private final LearningTaskScopePolicy scopes;

    public PlanTaskCredits(LearningCreditAccounting credits, LearningTaskScopePolicy scopes) {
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
    public CreditEntry creditEntry(CreditSelection credit, long assignment) {
        return credits.entry(credit.planId(), assignment);
    }

    @Override
    public void creditFact(CreditSelection credit, String person, long task,
                           long assignment, long submission, String review, boolean eligible, boolean extended) {
        var from = credit.period() == null ? credit.creditedOn() : credit.period().from();
        var through = credit.period() == null ? credit.creditedOn() : credit.period().through();
        credits.update(new CreditUpdate(credit.planId(), credit.revisionId(), person, task, assignment, submission,
                from, through, review, eligible, credit.project(), credit.creditedOn(), extended));
    }

    @Override
    public CreditProjection creditResult(CreditSelection credit, long assignment) {
        return credits.projection(credit.planId(), assignment);
    }
}
