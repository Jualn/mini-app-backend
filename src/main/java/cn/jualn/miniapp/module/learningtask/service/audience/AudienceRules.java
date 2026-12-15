package cn.jualn.miniapp.module.learningtask.service.audience;

import cn.jualn.miniapp.module.learningtask.model.AudienceFilter;
import cn.jualn.miniapp.module.learningtask.model.TaskAudience;
import cn.jualn.miniapp.module.learningtask.service.state.TaskText;
import java.util.HashSet;
import java.util.List;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.invalid;

/** Validate recipient scope inputs before resolution. */
public final class AudienceRules {
    private AudienceRules() {}

    public static void audience(TaskAudience a) {
        if (a == null || (a.personIds().isEmpty() && a.accountUserIds().isEmpty() && a.filters().isEmpty() && a.authorizedScopeId() == null) ||
                a.personIds().size() + a.accountUserIds().size() > 1000 || a.filters().size() > 20) {
            throw invalid("audience");
        }
        uniqueOpaqueIds(a.personIds(), "audience/persons/personIds");
        if (a.organizationSelections().size() > 100) throw invalid("audience/persons/organizationSelections");
        var selectedOrganizations = new HashSet<String>();
        for (var group : a.organizationSelections()) {
            if (group.organizationId() == null || group.organizationId().isBlank() || group.organizationId().length() > 128 ||
                    !selectedOrganizations.add(group.organizationId()) || group.personIds().isEmpty() ||
                    !a.personIds().containsAll(group.personIds()))
                throw invalid("audience/persons/organizationSelections");
            uniqueOpaqueIds(group.personIds(), "audience/persons/organizationSelections/personIds");
        }
        uniqueOpaqueIds(a.accountUserIds(), "audience/accounts/userIds");
        if (a.authorizedScopeId() != null) {
            uniqueOpaqueIds(List.of(a.authorizedScopeId()), "audience/authorizedScopeId");
        }
        for (AudienceFilter f : a.filters()) {
            if (f == null || (f.organizationIds().isEmpty() && f.identityIds().isEmpty() && f.developmentStageIds().isEmpty()
                    && f.cohortIds().isEmpty() && f.admissionYears().isEmpty())) {
                throw invalid("audience/filters");
            }
            for (List<String> values : List.of(f.organizationIds(), f.identityIds(), f.developmentStageIds(), f.cohortIds())) {
                if (values.size() > 1000) {
                    throw invalid("audience/filters");
                }
                uniqueOpaqueIds(values, "audience/filters");
            }
        }
    }

    private static void uniqueOpaqueIds(List<String> values, String field) {
        if (values.stream().anyMatch(id -> id == null || id.isEmpty() || TaskText.length(id) > 128) ||
                new HashSet<>(values).size() != values.size()) {
            throw invalid(field);
        }
    }
}
