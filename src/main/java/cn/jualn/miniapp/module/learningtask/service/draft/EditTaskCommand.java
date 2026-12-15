package cn.jualn.miniapp.module.learningtask.service.draft;

import cn.jualn.miniapp.module.learningtask.model.CreditSelection;
import cn.jualn.miniapp.module.learningtask.model.TaskAudience;
import cn.jualn.miniapp.module.learningtask.model.TaskRequirements;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Presence flags preserve omitted versus explicit null for nullable patch fields.
 */
public record EditTaskCommand(String title, String description, boolean articlePresent, Long articleId,
                   TaskRequirements requirements, Boolean reviewRequired, LocalDateTime firstDeadline,
                   TaskAudience audience, Boolean allowSupplement, boolean creditPresent, CreditSelection credit, List<Long> carriedAssignmentIds) {
    public EditTaskCommand(String title, String description, boolean articlePresent, Long articleId, TaskRequirements requirements,
                Boolean reviewRequired, LocalDateTime firstDeadline, TaskAudience audience) {
        this(title, description, articlePresent, articleId, requirements, reviewRequired, firstDeadline, audience, null, false, null, null);
    }
}
