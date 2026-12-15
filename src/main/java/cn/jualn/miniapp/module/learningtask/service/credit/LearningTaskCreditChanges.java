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
import cn.jualn.miniapp.module.learningtask.model.TaskDetail;
import cn.jualn.miniapp.module.learningtask.model.TaskWriteResult;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAction;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAuthority;
import cn.jualn.miniapp.module.learningtask.service.receipt.LearningTaskReceipts;
import cn.jualn.miniapp.module.learningtask.service.receipt.LearningTaskStorageJson;
import cn.jualn.miniapp.module.learningtask.service.receipt.TaskFingerprint;
import cn.jualn.miniapp.module.learningtask.service.review.EffectiveReview;
import cn.jualn.miniapp.module.learningtask.service.state.LockedTaskState;
import cn.jualn.miniapp.module.learningtask.service.state.TaskRules;
import cn.jualn.miniapp.module.learningtask.service.state.TaskSnapshots;
import cn.jualn.miniapp.module.learningtask.service.state.TaskVersions;
import java.math.BigInteger;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
    private final TaskAuthority authority;
    private final TaskCreditAccess credits;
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
            TaskAuthority authority, TaskCreditAccess credits,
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
        this.authority = authority;
        this.credits = credits;
        this.receipts = receipts;
        this.state = state;
        this.snapshots = snapshots;
        this.versions = versions;
        this.creditFacts = creditFacts;
        this.outcomes = outcomes;
        this.storage = storage;
        this.clock = clock;
    }

    public CreditChangePreview previewCredit(long taskId, CreditChangeCommand change, String key) {
        long actor = this.authority.authorize(TaskAction.CREDIT_MANAGE, taskId, null);
        var task = state.task(taskId);
        return receipts.onceWithCreditDetails(actor, "previewLearningTaskCreditChange", taskId, key, change, () -> {
            validateCreditChange(actor, task, change);
            var assignments = ledger.assignments(taskId);
            var expires = TaskRules.precision(PlatformTime.businessNow(clock)).plusMinutes(5);
            var id = java.util.UUID.randomUUID().toString();
            ledger.saveCreditPreview(new LearningTaskLedgerMapper.CreditPreview(id, taskId, actor, task.getRevision(),
                    assignmentFingerprint(assignments), expires, storage.write(change)));
            long pending = assignments.stream().filter(a -> "PENDING_REVIEW".equals(a.getProgress())).count();
            long rejected = assignments.stream().filter(a -> "REJECTED".equals(a.getProgress())).count();
            long credited = assignments.stream().filter(a -> "COMPLETED".equals(a.getProgress()) && storage.credit(task) != null
                    && "COUNTED".equals(this.credits.creditResult(storage.credit(task), a.getId()).get("state"))).count();
            return new CreditChangePreview(snapshot(task).task(), id,
                    expires.atZone(TimeConfig.BUSINESS_ZONE).toOffsetDateTime().toString(),
                    pending, rejected, credited, assignments.stream().filter(a -> a.getLatestSubmissionId() != null).count());
        }, result -> snapshot(result.task()), CreditChangePreview::legacyDetails, CreditChangePreview::replay);
    }

    public TaskWriteResult applyCredit(long taskId, String previewId, String tag, String key) {
        long actor = this.authority.authorize(TaskAction.CREDIT_MANAGE, taskId, null);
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
                this.authority.requireIndependentCorrection(actor, submission.getSubmittedByUserId(), assignment.getPersonId());
                if (old != null && (change.credit() == null || !old.planId().equals(change.credit().planId())))
                    this.credits.revokeCredit(old, assignment.getId(), change.reason());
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

    public CreditBackfillResult backfillCredit(long taskId, CreditBackfillCommand command, String key) {
        long actor = this.authority.authorize(TaskAction.CREDIT_MANAGE, taskId, null);
        var task = state.task(taskId);
        return receipts.onceWithCreditDetails(actor, "backfillLearningTaskCredit", taskId, key, command, () -> {
            this.credits.validateCreditManagement(actor, storage.read(task.getManagementTarget(), UnifiedModels.Target.class), command.credit(), false);
            var old = storage.credit(task);
            if (old != null && !old.period().equals(command.credit().period()))
                throw creditConflict("补算期间与任务已确认的业务期间不一致");
            var entries = new ArrayList<java.util.Map<String, Object>>();
            var skipped = new ArrayList<SkippedAssignment>();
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
                else if ("COUNTED".equals(this.credits.creditResult(command.credit(), assignmentId).get("state")))
                    reason = "ALREADY_COUNTED";
                if (reason != null) {
                    skipped.add(new SkippedAssignment(Long.toString(assignmentId), reason));
                    continue;
                }
                this.authority.requireIndependentCorrection(actor, submission.getSubmittedByUserId(), row.getPersonId());
                creditFacts.writeCredit(command.credit(), task, row, submission, "APPROVED");
                entries.add(this.credits.creditEntry(command.credit(), assignmentId));
                ledger.audit(taskId, assignmentId, actor, "backfillLearningTaskCredit", command.reason(), "NOT_CONFIGURED",
                        command.credit().planId(), false, TaskRules.precision(PlatformTime.businessNow(clock)));
            }
            return new CreditBackfillResult(snapshot(task).task(), entries, skipped);
        }, result -> snapshot(result.task()), CreditBackfillResult::legacyDetails, CreditBackfillResult::replay);
    }

    private void validateCreditChange(long actor, LearningTask task, CreditChangeCommand change) {
        var previous = storage.credit(task);
        var next = change.credit();
        if (Objects.equals(previous, next) || "DRAFT".equals(task.getStatus())
                || "CANCELLED".equals(task.getStatus()) && next != null)
            throw creditConflict("当前任务没有可执行的计分变更");
        var target = storage.read(task.getManagementTarget(), UnifiedModels.Target.class);
        if (previous != null) this.credits.validateCreditManagement(actor, target, previous, false);
        if (next != null) {
            if (!Boolean.TRUE.equals(task.getReviewRequired()) || ledger.assignments(task.getId()).stream().anyMatch(a -> a.getPersonId() == null))
                throw creditConflict("计分任务需要人员分配及成果审核");
            this.credits.validateCreditManagement(actor, target, next, true);
        }
    }

    private String assignmentFingerprint(List<LearningAssignment> rows) {
        return TaskFingerprint.hash(rows.stream().map(a -> a.getId() + ":" + a.getRevision()).collect(java.util.stream.Collectors.joining(";")));
    }

    private TaskWriteResult snapshot(LearningTask task) {
        return snapshots.result(task, null, null, null, TaskRules.precision(PlatformTime.businessNow(clock)));
    }

    private static TaskWriteResult snapshot(TaskDetail task) {
        return new TaskWriteResult(task, null, null, null, 0, 0);
    }

    public record CreditChangePreview(TaskDetail task, String previewId, String expiresAt,
                                      long pendingCount, long rejectedCount, long creditedCount, long affectedCount) {
        Map<String, Object> legacyDetails() {
            return Map.of("previewId", previewId, "expiresAt", expiresAt, "pendingCount", BigInteger.valueOf(pendingCount),
                    "rejectedCount", BigInteger.valueOf(rejectedCount), "creditedCount", BigInteger.valueOf(creditedCount),
                    "affectedCount", BigInteger.valueOf(affectedCount));
        }

        static CreditChangePreview replay(TaskDetail task, Map<String, Object> details) {
            return new CreditChangePreview(task, (String) details.get("previewId"), (String) details.get("expiresAt"),
                    ((Number) details.get("pendingCount")).longValue(), ((Number) details.get("rejectedCount")).longValue(),
                    ((Number) details.get("creditedCount")).longValue(), ((Number) details.get("affectedCount")).longValue());
        }
    }

    public record SkippedAssignment(String assignmentId, String reason) {}

    public record CreditBackfillResult(TaskDetail task, List<Map<String, Object>> entries, List<SkippedAssignment> skipped) {
        Map<String, Object> legacyDetails() {
            return Map.of("entries", entries, "skipped",
                    skipped.stream().map(value -> Map.of("assignmentId", value.assignmentId(), "reason", value.reason())).toList());
        }

        @SuppressWarnings("unchecked") // JSON from the original result: the Points entries are provider-owned.
        static CreditBackfillResult replay(TaskDetail task, Map<String, Object> details) {
            var skipped = (List<Map<String, String>>) details.get("skipped");
            return new CreditBackfillResult(task, (List<Map<String, Object>>) details.get("entries"),
                    skipped.stream().map(value -> new SkippedAssignment(value.get("assignmentId"), value.get("reason"))).toList());
        }
    }

    private static cn.jualn.miniapp.common.exception.ContractProblemException creditConflict(String message) {
        return cn.jualn.miniapp.common.exception.ContractProblemException.conflict("learning-credit-config-conflict", message);
    }
}
