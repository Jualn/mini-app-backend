package cn.jualn.miniapp.module.learningtask.model;

import java.util.List;

public record OrganizationSelection(String organizationId, List<String> personIds) {
    public OrganizationSelection {
        personIds = personIds == null ? List.of() : List.copyOf(personIds);
    }
}
