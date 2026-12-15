package cn.jualn.miniapp.module.person.api;

import java.time.LocalDate;

/** A development cohort owned by Person, independent of its storage representation. */
public record PersonCohort(String cohortId, String organizationId, String stageId, int number, LocalDate startsOn) {}
