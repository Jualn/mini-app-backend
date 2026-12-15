package cn.jualn.miniapp.module.learningtask.service.access;

import java.util.List;

/**
 * Explicit IDs or a proven LEARNING_TASK/GLOBAL grant; absence never implies global access.
 */
public record TaskReadScope(List<Long> taskIds, boolean namespaceGlobal) {
    public TaskReadScope {
        taskIds = List.copyOf(java.util.Objects.requireNonNull(taskIds));
    }

    public TaskReadScope(List<Long> taskIds) {
        this(taskIds, false);
    }

    public static TaskReadScope globalNamespace() {
        return new TaskReadScope(List.of(), true);
    }
}
