package cn.jualn.miniapp.module.learningtask.model;

import java.util.List;

public record AudienceFilter(List<String> organizationIds, List<String> identityIds, List<String> developmentStageIds,
                             List<String> cohortIds, List<Integer> admissionYears,
                             List<Integer> excludedAdmissionYears) {

    public AudienceFilter(List<String> organizationIds, List<String> identityIds, List<String> developmentStageIds) {
        this(organizationIds, identityIds, developmentStageIds, List.of(), List.of(), List.of());
    }

    public AudienceFilter {
        organizationIds = organizationIds == null ? List.of() : List.copyOf(organizationIds);
        identityIds = identityIds == null ? List.of() : List.copyOf(identityIds);
        developmentStageIds = developmentStageIds == null ? List.of() : List.copyOf(developmentStageIds);
        cohortIds = cohortIds == null ? List.of() : List.copyOf(cohortIds);
        admissionYears = admissionYears == null ? List.of() : List.copyOf(admissionYears);
        excludedAdmissionYears = excludedAdmissionYears == null ? List.of() : List.copyOf(excludedAdmissionYears);
    }
}
