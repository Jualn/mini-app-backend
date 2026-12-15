package cn.jualn.miniapp.module.learningtask.service.access;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.authorization.model.UnifiedModels;
import cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems;

/** LearningTask access capability consumed by workflow owners. */
public interface TaskAuthority {
    /**
     * Returns authenticated actor; checks capability AND task/person scope.
     * owner is locked persisted assignment userId, or locked task createdBy on CREATE replay.
     * It supplies a fact, never implicit permission. Scope checks must use current evidence, not a stale MVCC snapshot.
     */
    long authorize(TaskAction action, Long taskId, Long owner);

    default String audienceVersion(long actor, long task) {
        throw LearningTaskProblems.unavailable(LearningTaskProblems.Dependency.AUTHORIZATION);
    }

    TaskReadScope readableTasks();

    TaskReadScope reviewableTasks();

    void creationTarget(long actor, UnifiedModels.Target target);

    void finish(long actor, boolean user);

    default void validateReplacement(long actor, UnifiedModels.Target target, long previous, boolean publishing) {
        throw LearningTaskProblems.unavailable(LearningTaskProblems.Dependency.AUTHORIZATION);
    }

    default void requireIndependentCorrection(long actor, long submittedBy, String personId) {
        requireOtherReviewer(actor, submittedBy, personId);
    }

    default void requireOtherReviewer(long actor, long submittedBy, String personId) {
        if (actor == submittedBy)
            throw ContractProblemException.forbidden("Self review is not allowed");
    }
}
