package cn.jualn.miniapp.module.learningtask.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

public record TaskAudience(List<String> personIds, List<String> accountUserIds, List<AudienceFilter> filters,
                       String authorizedScopeId,
                       @JsonInclude(JsonInclude.Include.NON_EMPTY) List<OrganizationSelection> organizationSelections) {
    public TaskAudience(List<String> personIds, List<String> accountUserIds, List<AudienceFilter> filters, String authorizedScopeId) {
        this(personIds, accountUserIds, filters, authorizedScopeId, List.of());
    }
    public TaskAudience {
        personIds = personIds == null ? List.of() : List.copyOf(personIds);
        accountUserIds = accountUserIds == null ? List.of() : List.copyOf(accountUserIds);
        filters = filters == null ? List.of() : List.copyOf(filters);
        organizationSelections = organizationSelections == null ? List.of() : List.copyOf(organizationSelections);
    }
}
