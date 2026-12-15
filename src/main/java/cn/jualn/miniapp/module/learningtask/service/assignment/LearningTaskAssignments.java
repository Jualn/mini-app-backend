package cn.jualn.miniapp.module.learningtask.service.assignment;

import cn.jualn.miniapp.common.time.PlatformTime;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.learningtask.entity.LearningAssignment;
import cn.jualn.miniapp.module.learningtask.entity.LearningTask;
import cn.jualn.miniapp.module.learningtask.mapper.LearningSubmissionMapper;
import cn.jualn.miniapp.module.learningtask.mapper.LearningTaskLedgerMapper;
import cn.jualn.miniapp.module.learningtask.model.AllocationStatus;
import cn.jualn.miniapp.module.learningtask.model.AssignmentContext;
import cn.jualn.miniapp.module.learningtask.model.AssignmentDetail;
import cn.jualn.miniapp.module.learningtask.model.AssignmentProgress;
import cn.jualn.miniapp.module.learningtask.model.SubmissionWindow;
import cn.jualn.miniapp.module.learningtask.model.TaskRequirements;
import cn.jualn.miniapp.module.learningtask.service.access.AssignmentOwnership;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAction;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAuthority;
import cn.jualn.miniapp.module.learningtask.service.notification.TaskNoticeAcceptance;
import cn.jualn.miniapp.module.learningtask.service.notification.TaskNotices;
import cn.jualn.miniapp.module.learningtask.service.receipt.LearningTaskReceipts;
import cn.jualn.miniapp.module.learningtask.service.receipt.LearningTaskStorageJson;
import cn.jualn.miniapp.module.learningtask.service.state.LockedTaskState;
import cn.jualn.miniapp.module.learningtask.service.state.TaskRules;
import cn.jualn.miniapp.module.learningtask.service.state.TaskSnapshots;
import cn.jualn.miniapp.module.learningtask.service.state.TaskText;
import cn.jualn.miniapp.module.learningtask.service.state.TaskVersions;
import cn.jualn.miniapp.module.learningtask.service.submission.LearningTaskSubmissions;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.conflict;

/** AssignmentDetail administration, individual windows and personal confirmation. */
@Service
@Transactional(isolation = Isolation.REPEATABLE_READ)
public class LearningTaskAssignments {
    private final LearningSubmissionMapper submissions;
    private final LearningTaskLedgerMapper ledger;
    private final TaskAuthority authority;
    private final TaskNoticeAcceptance acceptance;
    private final TaskRecipients recipients;
    private final LearningTaskSubmissions materials;
    private final LearningTaskReceipts receipts;
    private final LockedTaskState state;
    private final TaskSnapshots snapshots;
    private final TaskVersions versions;
    private final TaskNotices noticeFactory;
    private final AssignmentOwnership ownership;
    private final LearningTaskStorageJson storage;
    private final Clock clock;

    public LearningTaskAssignments(
            LearningSubmissionMapper submissions,
            LearningTaskLedgerMapper ledger,
            TaskAuthority authority, TaskNoticeAcceptance acceptance, TaskRecipients recipients,
            LearningTaskSubmissions materials,
            LearningTaskReceipts receipts,
            LockedTaskState state,
            TaskSnapshots snapshots,
            TaskVersions versions,
            TaskNotices noticeFactory,
            AssignmentOwnership ownership,
            LearningTaskStorageJson storage,
            @Qualifier("applicationClock") Clock clock) {
        this.submissions = submissions;
        this.ledger = ledger;
        this.authority = authority;
        this.acceptance = acceptance;
        this.recipients = recipients;
        this.materials = materials;
        this.receipts = receipts;
        this.state = state;
        this.snapshots = snapshots;
        this.versions = versions;
        this.noticeFactory = noticeFactory;
        this.ownership = ownership;
        this.storage = storage;
        this.clock = clock;
    }

    public AssignmentContext window(long taskId, long assignmentId, SubmissionWindow command, String tag, String key) {
        boolean first = "FIRST_SUBMISSION".equals(command.kind());
        TaskAction action = first ? TaskAction.FIRST_WINDOW : TaskAction.LATE_WINDOW;
        long actor = this.authority.authorize(action, taskId, null);
        var task = state.task(taskId);
        var assignment = state.assignment(taskId, assignmentId);
        return receipts.onceAssignment(actor, false, "changeLearningTaskAssignmentWindow", assignmentId, key, command, () -> {
            versions.checkAssignment(tag, task, assignment);
            var now = TaskRules.precision(PlatformTime.businessNow(clock));
            var endsAt = TaskRules.precision(LocalDateTime.ofInstant(command.endsAt().toInstant(), TimeConfig.BUSINESS_ZONE));
            if (!TaskRules.active(assignment) || !"PUBLISHED".equals(task.getStatus()) || !now.isBefore(endsAt))
                throw cn.jualn.miniapp.common.exception.ContractProblemException.conflict("learning-window-conflict", "任务或期限不可补开");
            var reason = command.reason();
            String previous;
            if (first) {
                var old = assignment.effectiveFirstDeadline(task.getFirstDeadline());
                if (!"NOT_STARTED".equals(assignment.getProgress()) || now.isBefore(old))
                    throw cn.jualn.miniapp.common.exception.ContractProblemException.conflict("learning-window-conflict", "首交期限仍开放或已有提交");
                previous = old.toString();
                assignment.setPersonalFirstDeadline(endsAt);
                assignment.setFirstSubmissionWindow(storage.write(command));
            } else {
                var old = assignment.getSupplementDeadline();
                var latest = assignment.getLatestSubmissionId() == null ? null : submissions.lock(assignment.getLatestSubmissionId());
                if (!TaskRules.supplements(task) || !"REJECTED".equals(assignment.getProgress()) || old == null || now.isBefore(old)
                        || Boolean.TRUE.equals(assignment.getLateSupplementOpened()) || latest == null
                        || latest.getReviewedAt() == null || latest.getReviewedAt().isBefore(old))
                    throw cn.jualn.miniapp.common.exception.ContractProblemException.conflict("learning-window-conflict", "该成果尚不符合晚审批补正条件");
                previous = old.toString();
                assignment.setSupplementDeadline(endsAt);
                assignment.setLateSupplementOpened(true);
            }
            state.saveAssignment(assignment);
            ledger.audit(taskId, assignmentId, actor, "changeLearningTaskAssignmentWindow", reason, previous, endsAt.toString(), false, now);
            this.acceptance.reconcile(taskId, now);
            return snapshots.assignment(task, assignment, now);
        });
    }

    public AssignmentContext revoke(long taskId, long assignmentId, RevokeAssignmentCommand c, String tag, String key) {
        this.authority.authorize(TaskAction.REVOKE, taskId, null);
        LearningTask t = state.task(taskId);
        LearningAssignment a = state.assignment(taskId, assignmentId);
        long actor = this.authority.authorize(TaskAction.REVOKE, taskId, a.getUserId());
        return receipts.onceAssignment(actor, false, "revokeLearningTaskAssignment", assignmentId, key, c, () -> {
            versions.checkAssignment(tag, t, a);
            TaskRules.published(t);
            TaskText.reason(c.reason());
            if (!TaskRules.active(a)) {
                throw conflict("revocation-conflict");
            }
            if (a.getConfirmedAt() != null || a.getFirstSubmittedAt() != null || a.getCompletedAt() != null) {
                throw conflict("revocation-conflict");
            }
            LocalDateTime now = TaskRules.precision(PlatformTime.businessNow(clock));
            a.setAllocationStatus(AllocationStatus.REVOKED.name());
            a.setRevokedAt(now);
            a.setRevokedBy(actor);
            a.setRevocationReason(c.reason());
            state.saveAssignment(a);
            ledger.audit(taskId, assignmentId, actor, "revokeLearningTaskAssignment", c.reason(), "ACTIVE", "REVOKED", false, now);
            this.acceptance.accept(List.of(noticeFactory.notice(t, a, "ASSIGNMENT_REVOKED", assignmentId + ":REVOKED", null)));
            this.acceptance.reconcile(taskId, now);
            return snapshots.assignment(t, a, now);
        });
    }

    public AssignmentContext confirm(long taskId, long assignmentId, String tag, String key) {
        this.authority.authorize(TaskAction.CONFIRM, taskId, null);
        LearningTask t = state.task(taskId);
        LearningAssignment a = state.assignment(taskId, assignmentId);
        long user = ownership.owner(TaskAction.CONFIRM, taskId, a);
        return receipts.onceAssignment(user, true, "confirmLearningTask", assignmentId, key, Boolean.TRUE, () -> {
            LocalDateTime now = TaskRules.precision(PlatformTime.businessNow(clock));
            materials.checkMaterialWrite(tag, t, a, now);
            TaskRequirements r = storage.read(t.getRequirements(), TaskRequirements.class);
            if (!r.confirmationOnly() || !r.confirmationRequired() || t.getReviewRequired() || !AssignmentProgress.NOT_STARTED.name().equals(a.getProgress())) {
                throw conflict("submission-not-open");
            }
            TaskRules.open(t, a, now);
            a.setConfirmedAt(now);
            a.setConfirmedByUserId(user);
            a.setConfirmedBindingId(this.recipients.own(user, TaskRules.subject(a)));
            a.setCompletedAt(now);
            a.setProgress(AssignmentProgress.COMPLETED.name());
            state.saveAssignment(a);
            this.acceptance.reconcile(taskId, now);
            return snapshots.assignment(t, a, now);
        });
    }
}
