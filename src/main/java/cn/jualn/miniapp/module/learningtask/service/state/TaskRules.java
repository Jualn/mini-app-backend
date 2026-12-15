package cn.jualn.miniapp.module.learningtask.service.state;

import cn.jualn.miniapp.module.learningtask.entity.LearningAssignment;
import cn.jualn.miniapp.module.learningtask.entity.LearningTask;
import cn.jualn.miniapp.module.learningtask.model.AllocationStatus;
import cn.jualn.miniapp.module.learningtask.model.AssignmentProgress;
import cn.jualn.miniapp.module.learningtask.model.AssignmentSubject;
import cn.jualn.miniapp.module.learningtask.model.TaskStatus;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.Dependency;
import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.conflict;
import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.unavailable;

/** Shared task state predicates and version defaults. */
public final class TaskRules {
    private TaskRules() {}

    public static void published(LearningTask t) {
        if (!TaskStatus.PUBLISHED.name().equals(t.getStatus())) {
            throw conflict("state-conflict");
        }
    }

    public static boolean active(LearningAssignment a) {
        return AllocationStatus.ACTIVE.name().equals(a.getAllocationStatus());
    }

    public static void open(LearningTask t, LearningAssignment a, LocalDateTime now) {
        if (!TaskStatus.PUBLISHED.name().equals(t.getStatus()) || !active(a) || AssignmentProgress.COMPLETED.name().equals(a.getProgress())) {
            throw conflict("submission-not-open");
        }
        if (AssignmentProgress.PENDING_REVIEW.name().equals(a.getProgress())) {
            throw conflict("pending-submission");
        }
        LocalDateTime deadline = AssignmentProgress.REJECTED.name().equals(a.getProgress()) ? a.getSupplementDeadline() : a.effectiveFirstDeadline(t.getFirstDeadline());
        if (deadline == null || !now.isBefore(deadline)) {
            throw conflict("submission-not-open");
        }
    }

    public static AssignmentSubject subject(LearningAssignment assignment) {
        if ("PERSON".equals(assignment.getSubjectType())) return AssignmentSubject.person(assignment.getPersonId());
        if ("ACCOUNT".equals(assignment.getSubjectType()) && assignment.getUserId() != null)
            return AssignmentSubject.account(assignment.getUserId());
        throw unavailable(Dependency.PERSON_RESOLVER);
    }

    public static LocalDateTime precision(LocalDateTime time) {
        return time.truncatedTo(ChronoUnit.MICROS);
    }

    public static LocalDateTime max(LocalDateTime a, LocalDateTime b) {
        return a.isAfter(b) ? a : b;
    }

    public static boolean supplements(LearningTask task) {
        return !Boolean.FALSE.equals(task.getAllowSupplement());
    }

    public static long configuration(LearningTask task) {
        return task.getConfigurationVersion() == null ? 1 : task.getConfigurationVersion();
    }
}
