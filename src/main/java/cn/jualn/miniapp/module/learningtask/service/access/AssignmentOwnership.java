package cn.jualn.miniapp.module.learningtask.service.access;

import cn.jualn.miniapp.module.learningtask.entity.LearningAssignment;
import cn.jualn.miniapp.module.learningtask.service.assignment.TaskRecipients;
import cn.jualn.miniapp.module.learningtask.service.state.TaskRules;
import org.springframework.stereotype.Service;

/** Resolve the current user against a locked person or account assignment. */
@Service
public class AssignmentOwnership {
    private final TaskAuthority authority;
    private final TaskRecipients recipients;

    public AssignmentOwnership(
            TaskAuthority authority, TaskRecipients recipients) {
        this.authority = authority;
        this.recipients = recipients;
    }

    public long owner(TaskAction action, long taskId, LearningAssignment a) {
        long user = this.authority.authorize(action, taskId, null);
        this.recipients.own(user, TaskRules.subject(a));
        return user;
    }
}
