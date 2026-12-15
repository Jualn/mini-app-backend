package cn.jualn.miniapp.module.learningtask.service.draft;

import cn.jualn.miniapp.module.learningtask.model.TaskStatus;

public record AdminTaskQuery(int page, int pageSize, String q, TaskStatus status) {
}
