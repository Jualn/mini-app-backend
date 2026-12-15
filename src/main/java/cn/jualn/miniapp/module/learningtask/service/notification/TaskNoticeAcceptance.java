package cn.jualn.miniapp.module.learningtask.service.notification;

import java.time.LocalDateTime;
import java.util.List;

/** LearningTask notification capability consumed by workflow owners. */
public interface TaskNoticeAcceptance {
    /**
     * Mandatory local durable acceptance; never remote sends or afterCommit-only callbacks.
     */
    void accept(List<TaskNotice> notices);

    /**
     * Reconcile future reminder candidates, including invalidation on complete/revoke/close/cancel.
     */
    void reconcile(long taskId, LocalDateTime now);
}
