package cn.jualn.miniapp.module.learningtask.service.audience;

import cn.jualn.miniapp.module.learningtask.model.TaskAudience;
import cn.jualn.miniapp.module.learningtask.model.TaskRecipient;
import java.util.List;

/** LearningTask audience capability consumed by workflow owners. */
public interface TaskAudienceResolution {
    List<TaskRecipient> resolve(long actor, long taskId, TaskAudience audience);
}
