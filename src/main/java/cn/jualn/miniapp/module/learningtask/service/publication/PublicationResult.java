package cn.jualn.miniapp.module.learningtask.service.publication;

import cn.jualn.miniapp.module.learningtask.model.TaskDetail;

/** Applied audience and the resulting task representation. */
public record PublicationResult(TaskDetail task, int addedCount, int alreadyAssignedCount) {}
