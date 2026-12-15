package cn.jualn.miniapp.module.learningtask.service.credit;

import cn.jualn.miniapp.common.time.PlatformTime;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.authorization.model.UnifiedModels;
import cn.jualn.miniapp.module.learningtask.entity.LearningAssignment;
import cn.jualn.miniapp.module.learningtask.entity.LearningSubmission;
import cn.jualn.miniapp.module.learningtask.entity.LearningTask;
import cn.jualn.miniapp.module.learningtask.mapper.LearningAssignmentMapper;
import cn.jualn.miniapp.module.learningtask.mapper.LearningSubmissionMapper;
import cn.jualn.miniapp.module.learningtask.mapper.LearningTaskLedgerMapper;
import cn.jualn.miniapp.module.learningtask.model.AudiencePreview;
import cn.jualn.miniapp.module.learningtask.model.TaskSnapshot;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAction;
import cn.jualn.miniapp.module.learningtask.service.integration.LearningTaskProviders;
import cn.jualn.miniapp.module.learningtask.service.receipt.LearningTaskReceipts;
import cn.jualn.miniapp.module.learningtask.service.receipt.LearningTaskStorageJson;
import cn.jualn.miniapp.module.learningtask.service.receipt.TaskFingerprint;
import cn.jualn.miniapp.module.learningtask.service.review.EffectiveReview;
import cn.jualn.miniapp.module.learningtask.service.state.LockedTaskState;
import cn.jualn.miniapp.module.learningtask.service.state.TaskRules;
import cn.jualn.miniapp.module.learningtask.service.state.TaskSnapshots;
import cn.jualn.miniapp.module.learningtask.service.state.TaskVersions;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.conflict;
import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.missing;

/** Preview, apply or backfill a credit selection. */
@Service
@Transactional(isolation = Isolation.REPEATABLE_READ)
public class LearningTaskCreditChanges {
    private final LearningAssignmentMapper assignments;
    private final LearningSubmissionMapper submissions;
    private final LearningTaskLedgerMapper ledger;
    private final LearningTaskProviders providers;
    private final LearningTaskReceipts receipts;
    private final LockedTaskState state;
    private final TaskSnapshots snapshots;
    private final TaskVersions versions;
    private final LearningCreditFacts creditFacts;
    private final EffectiveReview outcomes;
    private final LearningTaskStorageJson storage;
    private final Clock clock;

    public LearningTaskCreditChanges(
            LearningAssignmentMapper assignments,
            LearningSubmissionMapper submissions,
            LearningTaskLedgerMapper ledger,
            LearningTaskProviders providers,
            LearningTaskReceipts receipts,
            LockedTaskState state,
            TaskSnapshots snapshots,
            TaskVersions versions,
            LearningCreditFacts creditFacts,
            EffectiveReview outcomes,
            LearningTaskStorageJson storage,
            @Qualifier("applicationClock") Clock clock) {
        this.assignments = assignments;
        this.submissions = submissions;
        this.ledger = ledger;
        this.providers = providers;
        this.receipts = receipts;
        this.state = state;
        this.snapshots = snapshots;
        this.versions = versions;
        this.creditFacts = creditFacts;
        this.outcomes = outcomes;
        this.storage = storage;
        this.clock = clock;
    }

    public TaskSnapshot previewCredit(long taskId, CreditChangeCommand change, String key) {
        long actor = providers.authorize(TaskAction.CREDIT_MANAGE, taskId, null);
        var task = state.task(taskId);
        return receipts.once(actor, false, "previewLearningTaskCreditChange", taskId, key, change, () -> {
            validateCreditChange(actor, task, change);
            var assignments = ledger.assignments(taskId);
            var expires = TaskRules.precision(PlatformTime.businessNow(clock)).plusMinutes(5);
            var id = java.util.UUID.randomUUID().toString();
            ledger.saveCreditPreview(new LearningTaskLedgerMapper.CreditPreview(id, taskId, actor, task.getRevision(),
                    assignmentFingerprint(assignments), expires, storage.write(change)));
            long pending = assignments.stream().filter(a -> "PENDING_REVIEW".equals(a.getProgress())).count();
            long rejected = assignments.stream().filter(a -> "REJECTED".equals(a.getProgress())).count();
            long credited = assignments.stream().filter(a -> "COMPLETED".equals(a.getProgress()) && storage.credit(task) != null
                    && "COUNTED".equals(providers.creditResult(storage.credit(task), a.getId()).get("state"))).count();
            return details(task, java.util.Map.of("previewId", id, "expiresAt",
                    expires.atZone(TimeConfig.BUSINESS_ZONE).toOffsetDateTime().toString(),
                    "pendingCount", java.math.BigInteger.valueOf(pending), "rejectedCount", java.math.BigInteger.valueOf(rejected),
                    "creditedCount", java.math.BigInteger.valueOf(credited), "affectedCount",
                    java.math.BigInteger.valueOf(assignments.stream().filter(a -> a.getLatestSubmissionId() != null).count())));
        });
    }

    public TaskSnapshot applyCredit(long taskId, String previewId, String tag, String key) {
        long actor = providers.authorize(TaskAction.CREDIT_MANAGE, taskId, null);
        var task = state.task(taskId);
        return receipts.once(actor, false, "applyLearningTaskCreditChange", taskId, key, previewId, () -> {
            versions.checkTask(tag, task);
            var preview = ledger.creditPreview(previewId);
            var assignments = ledger.assignments(taskId);
            var now = TaskRules.precision(PlatformTime.businessNow(clock));
            if (preview == null || preview.actorUserId() != actor || preview.taskId() != taskId)
                throw missing();
            if (preview.taskVersion() != task.getRevision() || !now.isBefore(preview.expiresAt())
                    || !preview.assignmentFingerprint().equals(assignmentFingerprint(assignments)))
                throw creditConflict("计分影响已变化，请重新预览");
            var change = storage.read(preview.representation(), CreditChangeCommand.class);
            validateCreditChange(actor, task, change);
            var old = storage.credit(task);
            for (var assignment : assignments) {
                if (assignment.getLatestSubmissionId() == null) continue;
                var submission = submissions.lock(assignment.getLatestSubmissionId());
                providers.requireIndependentCorrection(actor, submission.getSubmittedByUserId(), assignment.getPersonId());
                if (old != null && (change.credit() == null || !old.planId().equals(change.credit().planId())))
                    providers.revokeCredit(old, assignment.getId(), change.reason());
                if (change.credit() != null)
                    creditFacts.writeCredit(change.credit(), task, assignment, submission, outcomes.effectiveReview(assignment, submission));
                ledger.audit(taskId, assignment.getId(), actor, "applyLearningTaskCreditChange", change.reason(),
                        old == null ? "NOT_CONFIGURED" : old.planId(), change.credit() == null ? "NOT_CONFIGURED" : change.credit().planId(), false, now);
            }
            task.setCreditSelection(change.credit() == null ? null : storage.write(change.credit()));
            task.setConfigurationVersion(TaskRules.configuration(task) + 1);
            state.saveTask(task, now);
            return snapshots.result(task, null, null, null, now);
        });
    }

    public TaskSnapshot backfillCredit(long taskId, CreditBackfillCommand command, String key) {
        long actor = providers.authorize(TaskAction.CREDIT_MANAGE, taskId, null);
        var task = state.task(taskId);
        return receipts.once(actor, false, "backfillLearningTaskCredit", taskId, key, command, () -> {
            providers.validateCreditManagement(actor, storage.read(task.getManagementTarget(), UnifiedModels.Target.class), command.credit(), false);
            var old = storage.credit(task);
            if (old != null && !old.period().equals(command.credit().period()))
                throw creditConflict("补算期间与任务已确认的业务期间不一致");
            var entries = new ArrayList<java.util.Map<String, Object>>();
            var skipped = new ArrayList<java.util.Map<String, Object>>();
            for (long assignmentId : command.assignmentIds().stream().sorted().toList()) {
                var row = assignments.lock(assignmentId);
                String reason = null;
                LearningSubmission submission = null;
                if (row == null || row.getTaskId() != taskId) reason = "OUTSIDE_SCOPE";
                else if (row.getPersonId() == null) reason = "PERSON_REQUIRED";
                else if (row.getLatestSubmissionId() == null
                        || !"APPROVED".equals(outcomes.effectiveReview(row, submission = submissions.lock(row.getLatestSubmissionId()))))
                    reason = "NO_APPROVED_SUBMISSION";
                else if (!creditFacts.eligibleForCredit(row)) reason = "NOT_ON_TIME";
                else if ("COUNTED".equals(providers.creditResult(command.credit(), assignmentId).get("state")))
                    reason = "ALREADY_COUNTED";
                if (reason != null) {
                    skipped.add(java.util.Map.of("assignmentId", Long.toString(assignmentId), "reason", reason));
                    continue;
                }
                providers.requireIndependentCorrection(actor, submission.getSubmittedByUserId(), row.getPersonId());
                creditFacts.writeCredit(command.credit(), task, row, submission, "APPROVED");
                entries.add(providers.creditEntry(command.credit(), assignmentId));
                ledger.audit(taskId, assignmentId, actor, "backfillLearningTaskCredit", command.reason(), "NOT_CONFIGURED",
                        command.credit().planId(), false, TaskRules.precision(PlatformTime.businessNow(clock)));
            }
            return details(task, java.util.Map.of("entries", entries, "skipped", skipped));
        });
    }

    private void validateCreditChange(long actor, LearningTask task, CreditChangeCommand change) {
        var previous = storage.credit(task);
        var next = change.credit();
        if (Objects.equals(previous, next) || "DRAFT".equals(task.getStatus())
                || "CANCELLED".equals(task.getStatus()) && next != null)
            throw creditConflict("当前任务没有可执行的计分变更");
        var target = storage.read(task.getManagementTarget(), UnifiedModels.Target.class);
        if (previous != null) providers.validateCreditManagement(actor, target, previous, false);
        if (next != null) {
            if (!Boolean.TRUE.equals(task.getReviewRequired()) || ledger.assignments(task.getId()).stream().anyMatch(a -> a.getPersonId() == null))
                throw creditConflict("计分任务需要人员分配及成果审核");
            providers.validateCreditManagement(actor, target, next, true);
        }
    }

    private String assignmentFingerprint(List<LearningAssignment> rows) {
        return TaskFingerprint.hash(rows.stream().map(a -> a.getId() + ":" + a.getRevision()).collect(java.util.stream.Collectors.joining(";")));
    }

    private TaskSnapshot details(LearningTask task, java.util.Map<String, Object> values) {
        var result = snapshots.result(task, null, null, null, TaskRules.precision(PlatformTime.businessNow(clock)));
        return new TaskSnapshot(result.task(), null, null, null, 0, 0, values);
    }

    private static cn.jualn.miniapp.common.exception.ContractProblemException creditConflict(String message) {
        return cn.jualn.miniapp.common.exception.ContractProblemException.conflict("learning-credit-config-conflict", message);
    }
}
