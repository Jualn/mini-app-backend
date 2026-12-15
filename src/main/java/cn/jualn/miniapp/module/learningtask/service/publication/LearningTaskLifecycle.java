package cn.jualn.miniapp.module.learningtask.service.publication;

import cn.jualn.miniapp.common.time.PlatformTime;
import cn.jualn.miniapp.module.learningtask.entity.LearningTask;
import cn.jualn.miniapp.module.learningtask.mapper.LearningTaskLedgerMapper;
import cn.jualn.miniapp.module.learningtask.model.TaskStatus;
import cn.jualn.miniapp.module.learningtask.model.TaskWriteResult;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAction;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAuthority;
import cn.jualn.miniapp.module.learningtask.service.credit.TaskCreditAccess;
import cn.jualn.miniapp.module.learningtask.service.notification.TaskNotice;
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
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.conflict;
import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.invalid;

/** AdjustDeadlineCommand changes and terminal task transitions. */
@Service
@Transactional(isolation = Isolation.REPEATABLE_READ)
public class LearningTaskLifecycle {
    private final LearningTaskLedgerMapper ledger;
    private final TaskAuthority authority;
    private final TaskNoticeAcceptance acceptance;
    private final TaskCreditAccess credits;
    private final LearningTaskReceipts receipts;
    private final LockedTaskState state;
    private final TaskSnapshots snapshots;
    private final TaskVersions versions;
    private final TaskNotices noticeFactory;
    private final LearningTaskStorageJson storage;
    private final Clock clock;

    public LearningTaskLifecycle(
            LearningTaskLedgerMapper ledger,
            TaskAuthority authority, TaskNoticeAcceptance acceptance, TaskCreditAccess credits,
            LearningTaskReceipts receipts,
            LockedTaskState state,
            TaskSnapshots snapshots,
            TaskVersions versions,
            TaskNotices noticeFactory,
            LearningTaskStorageJson storage,
            @Qualifier("applicationClock") Clock clock) {
        this.ledger = ledger;
        this.authority = authority;
        this.acceptance = acceptance;
        this.credits = credits;
        this.receipts = receipts;
        this.state = state;
        this.snapshots = snapshots;
        this.versions = versions;
        this.noticeFactory = noticeFactory;
        this.storage = storage;
        this.clock = clock;
    }

    public TaskWriteResult deadline(long taskId, AdjustDeadlineCommand c, String tag, String key) {
        this.authority.authorize(TaskAction.DEADLINE, taskId, null);
        LearningTask t = state.task(taskId);
        long actor = this.authority.authorize(TaskAction.DEADLINE, taskId, null);
        return receipts.once(actor, false, "adjustLearningTaskDeadline", taskId, key, c, () -> {
            versions.checkTask(tag, t);
            TaskRules.published(t);
            TaskText.reason(c.reason());
            LocalDateTime now = TaskRules.precision(PlatformTime.businessNow(clock));
            if (c.firstDeadline() == null || !TaskRules.precision(c.firstDeadline()).isAfter(now)) {
                throw invalid("firstDeadline");
            }
            if (TaskRules.precision(c.firstDeadline()).equals(t.getFirstDeadline())) {
                return snapshots.result(t, null, null, null, now);
            }
            LocalDateTime old = t.getFirstDeadline();
            t.setFirstDeadline(TaskRules.precision(c.firstDeadline()));
            t.setDeadlineRevision(t.getDeadlineRevision() + 1);
            state.saveTask(t, now);
            List<TaskNotice> notices = new ArrayList<>();
            for (var a : ledger.assignments(taskId)) {
                if (TaskRules.active(a) && a.getPersonalFirstDeadline() == null) {
                    notices.add(noticeFactory.notice(t, a, "DEADLINE_CHANGED",
                            taskId + ":DEADLINE:" + t.getDeadlineRevision() + ":" + a.getId(), old));
                }
            }
            ledger.audit(taskId, null, actor, "adjustLearningTaskDeadline", c.reason(), old.toString(), c.firstDeadline().toString(), false, now);
            this.acceptance.accept(notices);
            this.acceptance.reconcile(taskId, now);
            return snapshots.result(t, null, null, null, now);
        });
    }

    public TaskWriteResult cancel(long taskId, String why, String tag, String key) {
        this.authority.authorize(TaskAction.CANCEL, taskId, null);
        LearningTask t = state.task(taskId);
        long actor = this.authority.authorize(TaskAction.CANCEL, taskId, null);
        return receipts.once(actor, false, "cancelLearningTask", taskId, key, why, () -> {
            versions.checkTask(tag, t);
            TaskRules.published(t);
            TaskText.reason(why);
            LocalDateTime now = TaskRules.precision(PlatformTime.businessNow(clock));
            t.setStatus(TaskStatus.CANCELLED.name());
            t.setCancelledAt(now);
            t.setCancelledBy(actor);
            t.setCancellationReason(why);
            state.saveTask(t, now);
            List<TaskNotice> notices = new ArrayList<>();
            var credit = storage.credit(t);
            for (var a : ledger.assignments(taskId)) {
                if (TaskRules.active(a)) {
                    if (credit != null && a.getLatestSubmissionId() != null && !"COMPLETED".equals(a.getProgress()))
                        this.credits.revokeCredit(credit, a.getId(), why);
                    notices.add(noticeFactory.notice(t, a, "CANCELLED", taskId + ":CANCELLED:" + a.getId(), null));
                }
            }
            ledger.audit(taskId, null, actor, "cancelLearningTask", why, "PUBLISHED", "CANCELLED", false, now);
            this.acceptance.accept(notices);
            this.acceptance.reconcile(taskId, now);
            return snapshots.result(t, null, null, null, now);
        });
    }

    public TaskWriteResult close(long taskId, String tag, String key) {
        this.authority.authorize(TaskAction.CLOSE, taskId, null);
        LearningTask t = state.task(taskId);
        long actor = this.authority.authorize(TaskAction.CLOSE, taskId, null);
        return receipts.once(actor, false, "closeLearningTask", taskId, key, List.of(), () -> {
            versions.checkTask(tag, t);
            TaskRules.published(t);
            LocalDateTime now = TaskRules.precision(PlatformTime.businessNow(clock));
            if (!LearningTaskClosure.evaluate(t.getStatus(), t.getFirstDeadline(), ledger.assignments(taskId), now).allowed()) {
                throw conflict("outstanding-work");
            }
            t.setStatus(TaskStatus.CLOSED.name());
            t.setClosedAt(now);
            state.saveTask(t, now);
            ledger.audit(taskId, null, actor, "closeLearningTask", null, "PUBLISHED", "CLOSED", false, now);
            this.acceptance.reconcile(taskId, now);
            return snapshots.result(t, null, null, null, now);
        });
    }
}
