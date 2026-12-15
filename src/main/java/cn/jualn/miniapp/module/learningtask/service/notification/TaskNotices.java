package cn.jualn.miniapp.module.learningtask.service.notification;

import cn.jualn.miniapp.module.learningtask.entity.LearningAssignment;
import cn.jualn.miniapp.module.learningtask.entity.LearningTask;
import cn.jualn.miniapp.module.learningtask.service.integration.LearningTaskProviders;
import cn.jualn.miniapp.module.learningtask.service.state.TaskRules;
import java.time.LocalDateTime;
import org.springframework.stereotype.Service;

/** Freeze the current recipient, binding and deadlines for durable acceptance. */
@Service
public class TaskNotices {
    private final LearningTaskProviders providers;

    public TaskNotices(
            LearningTaskProviders providers) {
        this.providers = providers;
    }

    public TaskNotice notice(LearningTask t, LearningAssignment a, String type, String occurrence, LocalDateTime old) {
        var target = providers.recipient(TaskRules.subject(a));
        return new TaskNotice(occurrence, type, t.getId(), a.getId(), target.deliveryUserId(), t.getTitle(), old, a.effectiveFirstDeadline(t.getFirstDeadline()), a.getSupplementDeadline(), TaskRules.subject(a), target.bindingId(), target.availability());
    }
}
