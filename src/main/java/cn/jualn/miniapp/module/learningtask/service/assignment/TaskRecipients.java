package cn.jualn.miniapp.module.learningtask.service.assignment;

import cn.jualn.miniapp.module.learningtask.model.AssignmentSubject;
import cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems;
import cn.jualn.miniapp.module.learningtask.model.TaskRecipient;

/** LearningTask assignment capability consumed by workflow owners. */
public interface TaskRecipients {
    default TaskRecipient recipient(AssignmentSubject subject) {
        throw LearningTaskProblems.unavailable(LearningTaskProblems.Dependency.PERSON_RESOLVER);
    }

    default String own(long actor, AssignmentSubject subject) {
        throw LearningTaskProblems.unavailable(LearningTaskProblems.Dependency.PERSON_RESOLVER);
    }
}
