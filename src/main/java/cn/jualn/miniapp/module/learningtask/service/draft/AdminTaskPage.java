package cn.jualn.miniapp.module.learningtask.service.draft;

import cn.jualn.miniapp.module.learningtask.model.TaskDetail;
import java.util.List;

public record AdminTaskPage(List<TaskDetail> items, int page, int pageSize, long totalItems) {
    public AdminTaskPage {
        items = List.copyOf(items);
    }
}
