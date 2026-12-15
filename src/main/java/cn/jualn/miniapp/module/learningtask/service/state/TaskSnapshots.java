package cn.jualn.miniapp.module.learningtask.service.state;

import cn.jualn.miniapp.module.authorization.model.UnifiedModels;
import cn.jualn.miniapp.module.learningtask.entity.LearningAssignment;
import cn.jualn.miniapp.module.learningtask.entity.LearningSubmission;
import cn.jualn.miniapp.module.learningtask.entity.LearningTask;
import cn.jualn.miniapp.module.learningtask.mapper.LearningAssignmentMapper;
import cn.jualn.miniapp.module.learningtask.model.AllocationStatus;
import cn.jualn.miniapp.module.learningtask.model.AssignmentContext;
import cn.jualn.miniapp.module.learningtask.model.AssignmentDetail;
import cn.jualn.miniapp.module.learningtask.model.AssignmentProgress;
import cn.jualn.miniapp.module.learningtask.model.ReviewCorrectionEvidence;
import cn.jualn.miniapp.module.learningtask.model.ReviewStatus;
import cn.jualn.miniapp.module.learningtask.model.SubmissionContext;
import cn.jualn.miniapp.module.learningtask.model.SubmissionDetail;
import cn.jualn.miniapp.module.learningtask.model.SubmissionWindow;
import cn.jualn.miniapp.module.learningtask.model.TaskAudience;
import cn.jualn.miniapp.module.learningtask.model.TaskDetail;
import cn.jualn.miniapp.module.learningtask.model.TaskRequirements;
import cn.jualn.miniapp.module.learningtask.model.TaskStatus;
import cn.jualn.miniapp.module.learningtask.service.credit.TaskCreditAccess;
import cn.jualn.miniapp.module.learningtask.service.draft.SaveDraftCommand;
import cn.jualn.miniapp.module.learningtask.service.draft.TaskArticles;
import cn.jualn.miniapp.module.learningtask.service.receipt.LearningTaskStorageJson;
import java.time.LocalDateTime;
import java.util.Set;
import org.springframework.stereotype.Service;

/** Build current business facts and historical receipt payloads, not HTTP representations. */
@Service
public class TaskSnapshots {
    private final LearningAssignmentMapper assignments;
    private final TaskArticles articles;
    private final TaskCreditAccess credits;
    private final LearningTaskStorageJson storage;

    public TaskSnapshots(
            LearningAssignmentMapper assignments,
            TaskArticles articles, TaskCreditAccess credits,
            LearningTaskStorageJson storage) {
        this.assignments = assignments;
        this.articles = articles;
        this.credits = credits;
        this.storage = storage;
    }

    public SaveDraftCommand definition(LearningTask t) {
        return new SaveDraftCommand(t.getTitle(), t.getDescription(), t.getArticleId(), storage.read(t.getRequirements(), TaskRequirements.class), t.getReviewRequired(), t.getFirstDeadline(), storage.read(t.getAudience(), TaskAudience.class), storage.read(t.getManagementTarget(), UnifiedModels.Target.class), TaskRules.supplements(t), storage.credit(t), t.getReplacesTaskId(),
                t.getCarriedAssignmentIds() == null ? null : storage.ids(t.getCarriedAssignmentIds()));
    }

    public TaskDetail taskDetail(LearningTask task) {
        Set<Long> visible = task.getArticleId() == null ? Set.of() : articles.publiclyVisibleArticles(Set.of(task.getArticleId()));
        return taskDetail(task, visible);
    }

    public AssignmentContext assignment(LearningTask task, LearningAssignment assignment, LocalDateTime now) {
        return new AssignmentContext(taskDetail(task), assignmentDetail(task, assignment, now));
    }

    public SubmissionContext submission(LearningTask task, LearningAssignment assignment, LearningSubmission submission, LocalDateTime now) {
        return new SubmissionContext(taskDetail(task), assignmentDetail(task, assignment, now), submissionDetail(submission));
    }

    public TaskDetail taskDetail(LearningTask t, Set<Long> visible) {
        SaveDraftCommand c = definition(t);
        return new TaskDetail(t.getId(), c.title(), c.description(), c.articleId(), TaskStatus.valueOf(t.getStatus()), c.requirements(),
                c.reviewRequired(), c.firstDeadline(), t.getDeadlineRevision(), c.audience(), t.getRevision(), t.getCreatedBy(),
                t.getCreatedAt(), t.getUpdatedAt(), t.getPublishedAt(), t.getClosedAt(), t.getCancelledAt(), t.getCancelledBy(), t.getCancellationReason(),
                t.getArticleId() == null ? null : (visible.contains(t.getArticleId()) ? "AVAILABLE" : "UNAVAILABLE"), c.managementTarget(), TaskRules.configuration(t), c.allowSupplement(), c.credit(), c.replacesTaskId(), c.carriedAssignmentIds());
    }

    private AssignmentDetail assignmentDetail(LearningTask t, LearningAssignment a, LocalDateTime now) {
        AssignmentProgress p = AssignmentProgress.valueOf(a.getProgress());
        String display;
        if (p == AssignmentProgress.COMPLETED) {
            display = "COMPLETED";
        } else if (!TaskRules.active(a)) {
            display = "REVOKED";
        } else if (TaskStatus.CANCELLED.name().equals(t.getStatus())) {
            display = "CANCELLED";
        } else if (p == AssignmentProgress.PENDING_REVIEW) {
            display = "PENDING_REVIEW";
        } else if (p == AssignmentProgress.REJECTED && a.getSupplementDeadline() != null && now.isBefore(a.getSupplementDeadline()) && TaskStatus.PUBLISHED.name().equals(t.getStatus())) {
            display = "RESUBMISSION_REQUIRED";
        } else if (p == AssignmentProgress.NOT_STARTED && now.isBefore(a.effectiveFirstDeadline(t.getFirstDeadline())) && TaskStatus.PUBLISHED.name().equals(t.getStatus())) {
            display = "NOT_STARTED";
        } else {
            display = "OVERDUE";
        }
        return new AssignmentDetail(a.getId(), a.getTaskId(), a.getUserId(), AllocationStatus.valueOf(a.getAllocationStatus()), p, display, a.getRevision(),
                a.getAssignedBy(), a.getAssignedAt(), a.getConfirmedAt(), a.getFirstSubmittedAt(), a.getOnTimeFirstSubmission(), a.getLatestSubmissionId(),
                a.getSupplementDeadline(), a.getCompletedAt(), a.getRevokedAt(), a.getRevokedBy(), a.getRevocationReason(), TaskRules.subject(a), a.getConfirmedByUserId(), a.getConfirmedBindingId(), a.effectiveFirstDeadline(t.getFirstDeadline()),
                storage.credit(t) == null ? null : this.credits.creditResult(storage.credit(t), a.getId()),
                storage.read(a.getFirstSubmissionWindow(), SubmissionWindow.class),
                storage.read(a.getLatestReviewCorrection(), ReviewCorrectionEvidence.class), a.getCarriedForwardFromAssignmentId());
    }

    public SubmissionDetail submissionDetail(LearningSubmission s) {
        return new SubmissionDetail(s.getId(), s.getAssignmentId(), s.getAttempt(), s.getText(), storage.ids(s.getFileIds()), s.getConfirmedAt(), s.getSubmittedAt(),
                ReviewStatus.valueOf(s.getReviewStatus()), s.getReviewedAt(), s.getReviewedBy(), s.getReviewReason(), s.getRevision(), s.getSubmittedByUserId(), TaskRules.subject(assignments.selectById(s.getAssignmentId())), s.getBindingId());
    }
}
