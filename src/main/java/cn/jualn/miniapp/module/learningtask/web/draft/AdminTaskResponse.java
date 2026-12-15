package cn.jualn.miniapp.module.learningtask.web.draft;

import cn.jualn.miniapp.module.authorization.model.UnifiedModels;
import cn.jualn.miniapp.module.learningtask.model.CreditSelection;
import cn.jualn.miniapp.module.learningtask.model.OrganizationSelection;
import cn.jualn.miniapp.module.learningtask.web.LearningTaskCounterSerializer;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import java.util.List;

/**
 * Canonical wire types: explicit string IDs, numeric counters, RFC3339 strings, absent optional fields.
 */

@JsonInclude(JsonInclude.Include.NON_NULL)
public record AdminTaskResponse(String taskId, String title, String description, String status, Article article,
                     Requirements requirements, boolean reviewRequired, String firstDeadline,
                     @JsonSerialize(using = LearningTaskCounterSerializer.class) long deadlineRevision,
                     Audience audience,
                     String createdAt, String updatedAt, String createdBy, String publishedAt, String closedAt,
                     String cancelledAt, String cancelledBy, String cancellationReason,
                     UnifiedModels.Target managementTarget, String configurationVersion, boolean allowSupplement, CreditSelection credit, String replacesTaskId, List<String> carriedAssignmentIds) {
    public record Requirements(boolean confirmationRequired, int minimumTextLength, int minimumFiles,
                               int maximumFiles, List<String> allowedFileKinds) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Filter(List<String> organizationIds, List<String> identityIds, List<String> developmentStageIds,
                         List<String> cohortIds, List<Integer> admissionYears, List<Integer> excludedAdmissionYears) {
        public Filter(List<String> organizationIds, List<String> identityIds, List<String> developmentStageIds) {
            this(organizationIds, identityIds, developmentStageIds, List.of(), List.of(), List.of());
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record OrganizationSelection(String organizationId, List<String> personIds) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Persons(List<String> personIds, List<Filter> filters, String authorizedScopeId,
                          List<OrganizationSelection> organizationSelections) {
        public Persons(List<String> personIds, List<Filter> filters, String authorizedScopeId) {
            this(personIds, filters, authorizedScopeId, null);
        }
    }

    public record Accounts(List<String> userIds) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Audience(Persons persons, Accounts accounts) {
    }

    public record Article(String articleId, String availability) {
    }
}
