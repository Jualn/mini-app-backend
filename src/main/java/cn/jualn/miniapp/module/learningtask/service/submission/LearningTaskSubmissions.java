package cn.jualn.miniapp.module.learningtask.service.submission;

import cn.jualn.miniapp.common.time.PlatformTime;
import cn.jualn.miniapp.module.learningtask.entity.LearningAssignment;
import cn.jualn.miniapp.module.learningtask.entity.LearningSubmission;
import cn.jualn.miniapp.module.learningtask.entity.LearningTask;
import cn.jualn.miniapp.module.learningtask.mapper.LearningSubmissionMapper;
import cn.jualn.miniapp.module.learningtask.mapper.LearningTaskLedgerMapper;
import cn.jualn.miniapp.module.learningtask.model.AssignmentProgress;
import cn.jualn.miniapp.module.learningtask.model.ReviewStatus;
import cn.jualn.miniapp.module.learningtask.model.SubmissionContext;
import cn.jualn.miniapp.module.learningtask.model.TaskRequirements;
import cn.jualn.miniapp.module.learningtask.service.access.AssignmentOwnership;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAction;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAuthority;
import cn.jualn.miniapp.module.learningtask.service.assignment.TaskRecipients;
import cn.jualn.miniapp.module.learningtask.service.credit.LearningCreditFacts;
import cn.jualn.miniapp.module.learningtask.service.notification.TaskNoticeAcceptance;
import cn.jualn.miniapp.module.learningtask.service.receipt.LearningTaskReceipts;
import cn.jualn.miniapp.module.learningtask.service.receipt.LearningTaskStorageJson;
import cn.jualn.miniapp.module.learningtask.service.state.LockedTaskState;
import cn.jualn.miniapp.module.learningtask.service.state.TaskRules;
import cn.jualn.miniapp.module.learningtask.service.state.TaskSnapshots;
import cn.jualn.miniapp.module.learningtask.service.state.TaskText;
import cn.jualn.miniapp.module.learningtask.service.state.TaskVersions;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.conflict;
import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.invalid;

/** Prepare text and private material outside locks; recheck and bind inside the final transaction. */
@Service
@Transactional(isolation = Isolation.REPEATABLE_READ)
public class LearningTaskSubmissions {
    private final LearningSubmissionMapper submissions;
    private final LearningTaskLedgerMapper ledger;
    private final TaskAuthority authority;
    private final TaskTextScreening screening;
    private final TaskRecipients recipients;
    private final TaskMaterialAccess materials;
    private final TaskNoticeAcceptance acceptance;
    private final TransactionTemplate writes;
    private final LearningTaskReceipts receipts;
    private final LockedTaskState state;
    private final TaskSnapshots snapshots;
    private final TaskVersions versions;
    private final LearningCreditFacts creditFacts;
    private final AssignmentOwnership ownership;
    private final LearningTaskStorageJson storage;
    private final Clock clock;

    public LearningTaskSubmissions(
            LearningSubmissionMapper submissions,
            LearningTaskLedgerMapper ledger,
            TaskAuthority authority, TaskTextScreening screening, TaskRecipients recipients, TaskMaterialAccess materials, TaskNoticeAcceptance acceptance,
            PlatformTransactionManager transactionManager,
            LearningTaskReceipts receipts,
            LockedTaskState state,
            TaskSnapshots snapshots,
            TaskVersions versions,
            LearningCreditFacts creditFacts,
            AssignmentOwnership ownership,
            LearningTaskStorageJson storage,
            @Qualifier("applicationClock") Clock clock) {
        this.submissions = submissions;
        this.ledger = ledger;
        this.authority = authority;
        this.screening = screening;
        this.recipients = recipients;
        this.materials = materials;
        this.acceptance = acceptance;
        this.writes = new TransactionTemplate(transactionManager);
        this.writes.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        this.receipts = receipts;
        this.state = state;
        this.snapshots = snapshots;
        this.versions = versions;
        this.creditFacts = creditFacts;
        this.ownership = ownership;
        this.storage = storage;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public SubmissionContext submit(long taskId, long assignmentId, SubmitMaterialCommand c, String tag, String key) {
        long user = this.authority.authorize(TaskAction.SUBMIT, taskId, null);
        boolean manual = cn.jualn.miniapp.common.web.MobileWebRequest.active();
        SubmissionContext replay = writes.execute(status -> {
            this.authority.authorize(TaskAction.SUBMIT, taskId, null);
            LearningTask t = state.task(taskId);
            LearningAssignment a = state.assignment(taskId, assignmentId);
            ownership.owner(TaskAction.SUBMIT, taskId, a);
            var request = receipts.request(user, true, "submitLearningTask", assignmentId, key, c);
            var stored = ledger.findRequest(request);
            if (stored != null) {
                if (!"PERSON_V66".equals(stored.getContractRevision())) throw conflict("idempotency-conflict");
                if (!request.getFingerprint().equals(stored.getFingerprint())) {
                    throw conflict("idempotency-conflict");
                }
                if (stored.getResult() != null) {
                    return storage.readSubmissionReceipt(stored.getResult());
                }
            }
            checkConfiguration(t, c);
            checkMaterialWrite(tag, t, a, TaskRules.precision(PlatformTime.businessNow(clock)));
            if (manual && !Boolean.TRUE.equals(t.getReviewRequired())) throw conflict("learning-web-review-required");
            material(c, storage.read(t.getRequirements(), TaskRequirements.class));
            return null;
        });
        if (replay != null) {
            return replay;
        }
        // Immutable SubmitMaterialCommand carries exactly the checked candidate into the final transaction.
        if (c.text() != null && !manual) {
            this.screening.textSafety(user, c.text());
        }
        return writes.execute(status -> {
            this.authority.authorize(TaskAction.SUBMIT, taskId, null);
            LearningTask t = state.task(taskId);
            LearningAssignment a = state.assignment(taskId, assignmentId);
            ownership.owner(TaskAction.SUBMIT, taskId, a);
            return receipts.onceSubmission(user, true, "submitLearningTask", assignmentId, key, c, () -> {
                ownership.owner(TaskAction.SUBMIT, taskId, a);
                LocalDateTime now = TaskRules.precision(PlatformTime.businessNow(clock));
                checkConfiguration(t, c);
                checkMaterialWrite(tag, t, a, now);
                if (manual && !Boolean.TRUE.equals(t.getReviewRequired()))
                    throw conflict("learning-web-review-required");
                TaskRequirements r = storage.read(t.getRequirements(), TaskRequirements.class);
                material(c, r);
                LearningSubmission s = new LearningSubmission();
                s.setSubmittedByUserId(user);
                s.setPersonId(a.getPersonId());
                s.setResponsibilityKey(TaskRules.subject(a).key());
                s.setBindingId(this.recipients.own(user, TaskRules.subject(a)));
                s.setTaskId(taskId);
                s.setAssignmentId(assignmentId);
                int attempt = 1;
                if (a.getLatestSubmissionId() != null) {
                    attempt = submissions.lock(a.getLatestSubmissionId()).getAttempt() + 1;
                }
                s.setAttempt(attempt);
                s.setText(c.text());
                s.setFileIds(storage.write(c.fileIds()));
                s.setSubmittedAt(now);
                s.setRevision(1L);
                if (r.confirmationRequired()) {
                    s.setConfirmedAt(now);
                    if (a.getConfirmedAt() == null) {
                        a.setConfirmedAt(now);
                        a.setConfirmedByUserId(user);
                        a.setConfirmedBindingId(this.recipients.own(user, TaskRules.subject(a)));
                    }
                }
                s.setReviewStatus(t.getReviewRequired() ? ReviewStatus.PENDING_REVIEW.name() : ReviewStatus.NOT_REQUIRED.name());
                submissions.insert(s);
                if (!c.fileIds().isEmpty()) {
                    this.materials.bindPrivateFiles(user, assignmentId, s.getId(), c.fileIds(), r);
                }
                if (a.getFirstSubmittedAt() == null) {
                    a.setFirstSubmittedAt(now);
                    a.setOnTimeFirstSubmission(now.isBefore(a.effectiveFirstDeadline(t.getFirstDeadline())));
                }
                a.setLatestSubmissionId(s.getId());
                a.setProgress(t.getReviewRequired() ? AssignmentProgress.PENDING_REVIEW.name() : AssignmentProgress.COMPLETED.name());
                if (!t.getReviewRequired()) {
                    a.setCompletedAt(now);
                }
                state.saveAssignment(a);
                creditFacts.updateCredit(t, a, s);
                this.acceptance.reconcile(taskId, now);
                return snapshots.submission(t, a, s, now);
            });
        });
    }

    private void material(SubmitMaterialCommand c, TaskRequirements r) {
        if (c == null) {
            throw invalid("submission");
        }
        if (c.text() != null && (TaskText.blank(c.text()) || TaskText.length(c.text()) > 10000)) {
            throw invalid("text");
        }
        if ((c.text() == null ? 0 : TaskText.trimmedLength(c.text())) < r.minimumTextLength()) {
            throw invalid("text");
        }
        uniqueIds(c.fileIds(), "fileIds");
        if (c.fileIds().size() < r.minimumFiles() || c.fileIds().size() > r.maximumFiles() ||
                (c.text() == null && c.fileIds().isEmpty())) {
            throw invalid("fileIds");
        }
        if (r.confirmationRequired() ? !Boolean.TRUE.equals(c.confirmed()) : c.confirmed() != null) {
            throw invalid("confirmed");
        }
    }

    private void uniqueIds(List<Long> values, String field) {
        if (values.stream().anyMatch(id -> id == null || id <= 0) || new HashSet<>(values).size() != values.size()) {
            throw invalid(field);
        }
    }

    private static void checkConfiguration(LearningTask task, SubmitMaterialCommand material) {
        var acknowledged = material.acknowledgedConfigurationVersion();
        if (acknowledged == null ? TaskRules.configuration(task) > 1 : !acknowledged.equals(Long.toString(TaskRules.configuration(task))))
            throw conflict("requirements-changed");
    }

    public void checkMaterialWrite(String tag, LearningTask task, LearningAssignment assignment, LocalDateTime now) {
        // A request queued across its window must be rejected by current time, even if the display ETag changed at the boundary.
        if ("PUBLISHED".equals(task.getStatus()) && TaskRules.active(assignment)
                && ("NOT_STARTED".equals(assignment.getProgress()) && !now.isBefore(assignment.effectiveFirstDeadline(task.getFirstDeadline()))
                || "REJECTED".equals(assignment.getProgress()) && assignment.getSupplementDeadline() != null && !now.isBefore(assignment.getSupplementDeadline()))) {
            TaskRules.open(task, assignment, now);
        }
        versions.checkAssignment(tag, task, assignment);
        TaskRules.open(task, assignment, now);
    }
}
