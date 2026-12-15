package cn.jualn.miniapp.module.learningtask.service.access;

import cn.jualn.miniapp.module.learningtask.entity.LearningAssignment;
import cn.jualn.miniapp.module.learningtask.service.integration.LearningTaskProviders;
import cn.jualn.miniapp.module.learningtask.service.state.TaskRules;
import org.springframework.stereotype.Service;

/** Resolve the current user against a locked person or account assignment. */
@Service
public class AssignmentOwnership {
    private final LearningTaskProviders providers;

    public AssignmentOwnership(
            LearningTaskProviders providers) {
        this.providers = providers;
    }

    public long owner(TaskAction action, long taskId, LearningAssignment a) {
        long user = providers.authorize(action, taskId, null);
        providers.own(user, TaskRules.subject(a));
        return user;
    }
}
