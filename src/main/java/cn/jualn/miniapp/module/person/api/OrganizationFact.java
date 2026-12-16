package cn.jualn.miniapp.module.person.api;

/** Person-owned organization facts. Visibility and authorization remain with the caller. */
public record OrganizationFact(String organizationId, String name, String status) {}
