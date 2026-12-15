package cn.jualn.miniapp.module.learningtask.service.integration;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.authorization.model.UnifiedModels;
import cn.jualn.miniapp.module.learningtask.model.AssignmentSubject;
import cn.jualn.miniapp.module.learningtask.model.CreditSelection;
import cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems;
import cn.jualn.miniapp.module.learningtask.model.TaskAudience;
import cn.jualn.miniapp.module.learningtask.model.TaskRecipient;
import cn.jualn.miniapp.module.learningtask.model.TaskRequirements;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAction;
import cn.jualn.miniapp.module.learningtask.service.access.TaskReadScope;
import cn.jualn.miniapp.module.learningtask.service.notification.TaskNotice;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

/**
 * Integration ports. No permissive production implementation is supplied.
 */
public interface LearningTaskProviders {
    /**
     * Returns authenticated actor; checks capability AND task/person scope.
     * owner is locked persisted assignment userId, or locked task createdBy on CREATE replay.
     * It supplies a fact, never implicit permission. Scope checks must use current evidence, not a stale MVCC snapshot.
     */
    long authorize(TaskAction action, Long taskId, Long owner);

    default TaskRecipient recipient(AssignmentSubject subject) {
        throw LearningTaskProblems.unavailable(LearningTaskProblems.Dependency.PERSON_RESOLVER);
    }

    default String own(long actor, AssignmentSubject subject) {
        throw LearningTaskProblems.unavailable(LearningTaskProblems.Dependency.PERSON_RESOLVER);
    }

    default String audienceVersion(long actor, long task) {
        throw LearningTaskProblems.unavailable(LearningTaskProblems.Dependency.AUTHORIZATION);
    }

    TaskReadScope readableTasks();

    TaskReadScope reviewableTasks();

    void creationTarget(long actor, UnifiedModels.Target target);

    List<TaskRecipient> resolve(long actor, long taskId, TaskAudience audience);

    void finish(long actor, boolean user);

    Set<Long> publiclyVisibleArticles(Set<Long> articleIds);

    /**
     * Complete stable userId union, with all dimensions, existence, eligibility and scope validated.
     */
    List<TaskRecipient> resolve(long actor, TaskAudience audience);

    void article(long actor, long articleId);

    void textSafety(long actor, String text);

    /**
     * Publication must not create assignments that require unavailable material capabilities.
     * Includes full private upload/register/read/safety/retention when maximumFiles > 0.
     */
    void publicationCapabilities(TaskRequirements requirements);

    default void validateReplacement(long actor, UnifiedModels.Target target, long previous, boolean publishing) {
        throw LearningTaskProblems.unavailable(LearningTaskProblems.Dependency.AUTHORIZATION);
    }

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

    default void preparePublicationCapabilities(TaskRequirements requirements) {
        publicationCapabilities(requirements);
    }

    default void requireIndependentCorrection(long actor, long submittedBy, String personId) {
        requireOtherReviewer(actor, submittedBy, personId);
    }

    default void requireOtherReviewer(long actor, long submittedBy, String personId) {
        if (actor == submittedBy)
            throw ContractProblemException.forbidden("Self review is not allowed");
    }

    /**
     * Validate private immutable objects and bind ALL historical references in the same local transaction.
     */
    void bindPrivateFiles(long userId, long assignmentId, long submissionId, List<Long> files, TaskRequirements requirements);

    /**
     * Mandatory local durable acceptance; never remote sends or afterCommit-only callbacks.
     */
    void accept(List<TaskNotice> notices);

    /**
     * Reconcile future reminder candidates, including invalidation on complete/revoke/close/cancel.
     */
    void reconcile(long taskId, LocalDateTime now);
}
