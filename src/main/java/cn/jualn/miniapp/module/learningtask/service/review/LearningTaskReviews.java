package cn.jualn.miniapp.module.learningtask.service.review;

import cn.jualn.miniapp.common.time.PlatformTime;
import cn.jualn.miniapp.common.web.StrongEtag;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.learningtask.api.ReviewCorrectionCommand;
import cn.jualn.miniapp.module.learningtask.entity.LearningAssignment;
import cn.jualn.miniapp.module.learningtask.entity.LearningSubmission;
import cn.jualn.miniapp.module.learningtask.entity.LearningTask;
import cn.jualn.miniapp.module.learningtask.mapper.LearningSubmissionMapper;
import cn.jualn.miniapp.module.learningtask.mapper.LearningTaskLedgerMapper;
import cn.jualn.miniapp.module.learningtask.model.AssignmentDetail;
import cn.jualn.miniapp.module.learningtask.model.AssignmentProgress;
import cn.jualn.miniapp.module.learningtask.model.LearningTaskEtags;
import cn.jualn.miniapp.module.learningtask.model.ReviewCorrectionEvidence;
import cn.jualn.miniapp.module.learningtask.model.ReviewStatus;
import cn.jualn.miniapp.module.learningtask.model.SubmissionContext;
import cn.jualn.miniapp.module.learningtask.model.TaskStatus;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAction;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAuthority;
import cn.jualn.miniapp.module.learningtask.service.credit.LearningCreditFacts;
import cn.jualn.miniapp.module.learningtask.service.notification.TaskNoticeAcceptance;
import cn.jualn.miniapp.module.learningtask.service.notification.TaskNotices;
import cn.jualn.miniapp.module.learningtask.service.receipt.LearningTaskReceipts;
import cn.jualn.miniapp.module.learningtask.service.receipt.LearningTaskStorageJson;
import cn.jualn.miniapp.module.learningtask.service.state.LockedTaskState;
import cn.jualn.miniapp.module.learningtask.service.state.TaskRules;
import cn.jualn.miniapp.module.learningtask.service.state.TaskSnapshots;
import cn.jualn.miniapp.module.learningtask.service.state.TaskText;
import cn.jualn.miniapp.module.learningtask.service.state.TaskVersions;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.conflict;
import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.invalid;
import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.missing;

/** Review and correction share the same assignment progress and evidence rules. */
@Service
@Transactional(isolation = Isolation.REPEATABLE_READ)
public class LearningTaskReviews {
    private final LearningTaskSubmitterSummaryReader summaries;
    private final LearningSubmissionMapper submissions;
    private final LearningTaskLedgerMapper ledger;
    private final TaskAuthority authority;
    private final TaskNoticeAcceptance acceptance;
    private final LearningTaskReceipts receipts;
    private final LockedTaskState state;
    private final TaskSnapshots snapshots;
    private final TaskVersions versions;
    private final LearningCreditFacts creditFacts;
    private final EffectiveReview outcomes;
    private final TaskNotices noticeFactory;
    private final LearningTaskStorageJson storage;
    private final Clock clock;

    public LearningTaskReviews(
            LearningTaskSubmitterSummaryReader summaries,
            LearningSubmissionMapper submissions,
            LearningTaskLedgerMapper ledger,
            TaskAuthority authority, TaskNoticeAcceptance acceptance,
            LearningTaskReceipts receipts,
            LockedTaskState state,
            TaskSnapshots snapshots,
            TaskVersions versions,
            LearningCreditFacts creditFacts,
            EffectiveReview outcomes,
            TaskNotices noticeFactory,
            LearningTaskStorageJson storage,
            @Qualifier("applicationClock") Clock clock) {
        this.summaries = summaries;
        this.submissions = submissions;
        this.ledger = ledger;
        this.authority = authority;
        this.acceptance = acceptance;
        this.receipts = receipts;
        this.state = state;
        this.snapshots = snapshots;
        this.versions = versions;
        this.creditFacts = creditFacts;
        this.outcomes = outcomes;
        this.noticeFactory = noticeFactory;
        this.storage = storage;
        this.clock = clock;
    }

    public AssignmentDetail correct(long taskId, long assignmentId, ReviewCorrectionCommand command, String tag, String key) {
        long actor = this.authority.authorize(TaskAction.REVIEW_CORRECT, taskId, null);
        var task = state.task(taskId);
        var assignment = state.assignment(taskId, assignmentId);
        var submission = submissions.lock(command.submissionId());
        if (submission == null || !submission.getAssignmentId().equals(assignmentId) || !submission.getTaskId().equals(taskId))
            throw missing();
        this.authority.requireIndependentCorrection(actor, submission.getSubmittedByUserId(), submission.getPersonId());
        return receipts.onceSubmission(actor, false, "correctLearningTaskReview", assignmentId, key, command, () -> {
            versions.checkAssignment(tag, task, assignment);
            return applyReviewedCorrection(actor, task, assignment, submission, command);
        }).assignment();
    }

    SubmissionContext applyReviewedCorrection(long actor, LearningTask task, LearningAssignment assignment,
                                           LearningSubmission submission, ReviewCorrectionCommand command) {
        if (!TaskRules.active(assignment) || !Objects.equals(assignment.getLatestSubmissionId(), submission.getId())
                || !Set.of("APPROVED", "REJECTED").contains(outcomes.effectiveReview(assignment, submission))
                || "REOPEN".equals(command.decision()) && !"PUBLISHED".equals(task.getStatus()))
            throw cn.jualn.miniapp.common.exception.ContractProblemException.conflict(
                    "learning-review-correction-conflict", "当前成果不能复核");
        var now = TaskRules.precision(PlatformTime.businessNow(clock));
        var effective = appendCorrection(actor, assignment, submission, command.decision(), command.reason(), now);
        applyCorrectionProgress(task, assignment, effective, now);
        state.saveAssignment(assignment);
        creditFacts.updateCredit(task, assignment, submission, effective);
        this.acceptance.reconcile(task.getId(), now);
        return snapshots.submission(task, assignment, submission, now);
    }

    private String appendCorrection(long actor, LearningAssignment assignment, LearningSubmission submission,
                                    String decision, String reason, LocalDateTime now) {
        var evidence = new ReviewCorrectionEvidence(java.util.UUID.randomUUID().toString(),
                submission.getId().toString(), Long.toString(actor),
                now.atZone(TimeConfig.BUSINESS_ZONE).toOffsetDateTime(), decision, reason);
        String representation = storage.write(evidence);
        ledger.reviewCorrection(evidence.correctionId(), assignment.getId(), submission.getId(), now, representation);
        assignment.setLatestReviewCorrection(representation);
        return outcomes.effectiveReview(assignment, submission);
    }

    private void applyCorrectionProgress(LearningTask task, LearningAssignment assignment, String outcome, LocalDateTime now) {
        switch (outcome) {
            case "APPROVED" -> {
                assignment.setProgress("COMPLETED");
                if (assignment.getCompletedAt() == null) assignment.setCompletedAt(now);
            }
            case "REJECTED" -> {
                assignment.setProgress("REJECTED");
                assignment.setCompletedAt(null);
                if (TaskRules.supplements(task) && assignment.getSupplementDeadline() == null)
                    assignment.setSupplementDeadline(TaskRules.max(assignment.effectiveFirstDeadline(task.getFirstDeadline()), now.plusHours(72)));
            }
            case "PENDING_REVIEW" -> {
                assignment.setProgress("PENDING_REVIEW");
                assignment.setCompletedAt(null);
            }
            default -> throw new IllegalStateException("Invalid corrected review outcome");
        }
    }

    public SubmissionContext review(long taskId, long assignmentId, long submissionId, ReviewSubmissionCommand c, String tag, String key) {
        this.authority.authorize(TaskAction.REVIEW, taskId, null);
        LearningTask t = state.task(taskId);
        LearningAssignment a = state.assignment(taskId, assignmentId);
        LearningSubmission s = submissions.lock(submissionId);
        if (s == null || s.getAssignmentId() != assignmentId || s.getTaskId() != taskId) {
            throw missing();
        }
        long actor = this.authority.authorize(TaskAction.REVIEW, taskId, a.getUserId());
        this.authority.requireOtherReviewer(actor, s.getSubmittedByUserId(), s.getPersonId());
        return receipts.onceSubmission(actor, false, "reviewLearningTaskSubmission", submissionId, key, c, () -> {
            StrongEtag.requireStrict(tag, LearningTaskEtags.reviewResource(snapshots.submission(t, a, s, TaskRules.precision(PlatformTime.businessNow(clock))), summaries.read(snapshots.submissionDetail(s))), submissionId, s.getRevision());
            if (!TaskStatus.PUBLISHED.name().equals(t.getStatus()) || !TaskRules.active(a) || !Objects.equals(a.getLatestSubmissionId(), submissionId) ||
                    !AssignmentProgress.PENDING_REVIEW.name().equals(a.getProgress()) || !ReviewStatus.PENDING_REVIEW.name().equals(outcomes.effectiveReview(a, s))) {
                throw conflict("review-conflict");
            }
            if (c.decision() == null) {
                throw invalid("decision");
            }
            if (c.decision() == ReviewDecision.REJECT) {
                TaskText.reason(c.reason());
            } else if (c.reason() != null) {
                TaskText.reason(c.reason());
            }
            LocalDateTime now = TaskRules.precision(PlatformTime.businessNow(clock));
            boolean approved = c.decision() == ReviewDecision.APPROVE;
            if (!ReviewStatus.PENDING_REVIEW.name().equals(s.getReviewStatus())) {
                var corrected = appendCorrection(actor, a, s, c.decision().name(),
                        c.reason() == null ? "重新审核已通过" : c.reason(), now);
                applyCorrectionProgress(t, a, corrected, now);
                state.saveAssignment(a);
                creditFacts.updateCredit(t, a, s, corrected);
                this.acceptance.reconcile(taskId, now);
                return snapshots.submission(t, a, s, now);
            }
            s.setReviewStatus(approved ? ReviewStatus.APPROVED.name() : ReviewStatus.REJECTED.name());
            s.setReviewedAt(now);
            s.setReviewedBy(actor);
            s.setReviewReason(c.reason());
            s.setRevision(s.getRevision() + 1);
            if (submissions.saveLocked(s) != 1) {
                throw conflict("review-conflict");
            }
            a.setProgress(approved ? AssignmentProgress.COMPLETED.name() : AssignmentProgress.REJECTED.name());
            if (approved) {
                a.setCompletedAt(now);
            } else if (TaskRules.supplements(t) && a.getSupplementDeadline() == null) {
                a.setSupplementDeadline(TaskRules.max(a.effectiveFirstDeadline(t.getFirstDeadline()), now.plusHours(72)));
            }
            state.saveAssignment(a);
            creditFacts.updateCredit(t, a, s);
            ledger.audit(taskId, assignmentId, actor, "reviewLearningTaskSubmission", c.reason(), "PENDING_REVIEW", s.getReviewStatus(), false, now);
            this.acceptance.accept(List.of(noticeFactory.notice(t, a, approved ? "REVIEW_APPROVED" : "REVIEW_REJECTED",
                    submissionId + ":" + s.getReviewStatus(), null)));
            this.acceptance.reconcile(taskId, now);
            return snapshots.submission(t, a, s, now);
        });
    }
}
