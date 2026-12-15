package cn.jualn.miniapp.module.learningtask.web.audience;

import java.util.List;

public record AudienceSelectionRequest(AudienceSelectionRequest.Persons persons, AudienceSelectionRequest.Accounts accounts) {
    public record Filter(List<String> organizationIds, List<String> identityIds, List<String> developmentStageIds,
                         List<String> cohortIds, List<Integer> admissionYears, List<Integer> excludedAdmissionYears) {
        public Filter(List<String> organizationIds, List<String> identityIds, List<String> developmentStageIds) {
            this(organizationIds, identityIds, developmentStageIds, List.of(), List.of(), List.of());
        }
    }

    public record OrganizationSelection(String organizationId, List<String> personIds) {}

    public record Persons(List<String> personIds, List<Filter> filters, String authorizedScopeId,
                          List<OrganizationSelection> organizationSelections) {
        public Persons(List<String> personIds, List<Filter> filters, String authorizedScopeId) {
            this(personIds, filters, authorizedScopeId, null);
        }
    }

    public record Accounts(List<String> userIds) {
    }
}
