package cn.jualn.miniapp.module.learningtask.service.draft;

import cn.jualn.miniapp.module.authorization.model.UnifiedModels;
import cn.jualn.miniapp.module.learningtask.model.CreditSelection;
import cn.jualn.miniapp.module.learningtask.model.TaskAudience;
import cn.jualn.miniapp.module.learningtask.model.TaskRequirements;
import java.time.LocalDateTime;
import java.util.List;

public record SaveDraftCommand(String title, String description, Long articleId, TaskRequirements requirements,
                   boolean reviewRequired, LocalDateTime firstDeadline, TaskAudience audience,
                   UnifiedModels.Target managementTarget, boolean allowSupplement, CreditSelection credit, Long replacesTaskId, List<Long> carriedAssignmentIds) {
    public SaveDraftCommand(String title, String description, Long articleId, TaskRequirements requirements, boolean reviewRequired,
                LocalDateTime firstDeadline, TaskAudience audience, UnifiedModels.Target managementTarget) {
        this(title, description, articleId, requirements, reviewRequired, firstDeadline, audience, managementTarget, true, null, null, null);
    }

    public SaveDraftCommand(String title, String description, Long articleId, TaskRequirements requirements, boolean reviewRequired, LocalDateTime firstDeadline, TaskAudience audience) {
        this(title, description, articleId, requirements, reviewRequired, firstDeadline, audience, null, true, null, null, null);
    }
}
