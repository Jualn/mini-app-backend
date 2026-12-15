package cn.jualn.miniapp.module.learningtask.web.assignment;

import cn.jualn.miniapp.module.authorization.model.UnifiedModels;
import cn.jualn.miniapp.module.learningtask.model.CreditSelection;
import cn.jualn.miniapp.module.learningtask.web.LearningTaskCounterSerializer;
import cn.jualn.miniapp.module.learningtask.web.draft.AdminTaskResponse;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record AssignedTaskResponse(String taskId, String title, String description, String status,
                   AdminTaskResponse.Article article,
                   AdminTaskResponse.Requirements requirements, boolean reviewRequired, String firstDeadline,
                   @JsonSerialize(using = LearningTaskCounterSerializer.class) long deadlineRevision,
                   String createdAt, String updatedAt, String createdBy, String publishedAt, String closedAt,
                   String cancelledAt,
                   String cancelledBy, String cancellationReason,
                   UnifiedModels.Target managementTarget, String configurationVersion, boolean allowSupplement, CreditSelection credit, String replacesTaskId, List<String> carriedAssignmentIds) {
}
