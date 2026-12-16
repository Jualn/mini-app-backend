package cn.jualn.miniapp.module.person.api;

/** Aggregate returned by an authorized Person directory query plan. */
public record OrganizationGroup(String organizationId, long totalPersons) {}
