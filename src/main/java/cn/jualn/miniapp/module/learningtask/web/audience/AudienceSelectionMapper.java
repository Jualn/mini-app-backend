package cn.jualn.miniapp.module.learningtask.web.audience;

import cn.jualn.miniapp.module.learningtask.model.AudienceFilter;
import cn.jualn.miniapp.module.learningtask.model.OrganizationSelection;
import cn.jualn.miniapp.module.learningtask.model.TaskAudience;
import java.util.List;

public final class AudienceSelectionMapper {
    private AudienceSelectionMapper() {}

    public static TaskAudience audience(AudienceSelectionRequest value) {
        if (value == null) return null;
        var persons = value.persons();
        return new TaskAudience(persons == null ? List.of() : persons.personIds(), value.accounts() == null ? List.of() : value.accounts().userIds(),
                persons == null ? List.of() : persons.filters().stream().map(f -> new AudienceFilter(f.organizationIds(), f.identityIds(), f.developmentStageIds(),
                        f.cohortIds(), f.admissionYears(), f.excludedAdmissionYears())).toList(), persons == null ? null : persons.authorizedScopeId(),
                persons == null || persons.organizationSelections() == null ? List.of() : persons.organizationSelections().stream()
                        .map(g -> new OrganizationSelection(g.organizationId(), g.personIds())).toList());
    }
}
