package cn.jualn.miniapp.module.learningtask.service.notification;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.Dependency;
import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.unavailable;

@Component
public class DurableTaskNoticeAcceptance implements TaskNoticeAcceptance {
    private final LearningTaskNotifications notifications;

    public DurableTaskNoticeAcceptance(LearningTaskNotifications notifications) {
        this.notifications = notifications;
    }

    @Override
    public void accept(List<TaskNotice> notices) {
        try {
            notifications.accept(notices);
        } catch (org.springframework.dao.DataAccessException failure) {
            throw notificationUnavailable(failure);
        }
    }

    @Override
    public void reconcile(long taskId, LocalDateTime now) {
        try {
            notifications.reconcile(taskId, now);
        } catch (org.springframework.dao.DataAccessException failure) {
            throw notificationUnavailable(failure);
        }
    }

    private cn.jualn.miniapp.common.exception.ContractProblemException notificationUnavailable(RuntimeException failure) {
        var problem = unavailable(Dependency.NOTIFICATION_ACCEPTANCE);
        problem.initCause(failure);
        return problem;
    }
}
