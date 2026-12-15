package cn.jualn.miniapp.module.learningtask.service.credit;

import cn.jualn.miniapp.module.authorization.model.UnifiedModels;
import cn.jualn.miniapp.module.learningtask.model.CreditSelection;
import cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems;

/** LearningTask credit capability consumed by workflow owners. */
public interface TaskCreditAccess {
    default void validateCreditManagement(long actor, UnifiedModels.Target taskTarget, CreditSelection credit, boolean newSelection) {
        throw LearningTaskProblems.unavailable(LearningTaskProblems.Dependency.AUTHORIZATION);
    }

    default void revokeCredit(CreditSelection credit, long assignment, String reason) {
        throw LearningTaskProblems.unavailable(LearningTaskProblems.Dependency.AUTHORIZATION);
    }

    default java.util.Map<String, Object> creditEntry(CreditSelection credit, long assignment) {
        throw LearningTaskProblems.unavailable(LearningTaskProblems.Dependency.AUTHORIZATION);
    }

    default void validateCredit(long actor, Long taskId, UnifiedModels.Target taskTarget, CreditSelection credit) {
        throw LearningTaskProblems.unavailable(LearningTaskProblems.Dependency.AUTHORIZATION);
    }

    default void creditFact(CreditSelection credit, String person, long task, long assignment, long submission,
                            String review, boolean eligible, boolean extended) {
        creditFact(credit, person, task, assignment, submission, review, eligible);
    }

    default void creditFact(CreditSelection credit, String person, long task, long assignment, long submission,
                            String review, boolean eligible) {
        throw LearningTaskProblems.unavailable(LearningTaskProblems.Dependency.AUTHORIZATION);
    }

    default java.util.Map<String, Object> creditResult(CreditSelection credit, long assignment) {
        throw LearningTaskProblems.unavailable(LearningTaskProblems.Dependency.AUTHORIZATION);
    }
}
