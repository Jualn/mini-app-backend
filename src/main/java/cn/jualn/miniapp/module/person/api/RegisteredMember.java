package cn.jualn.miniapp.module.person.api;

/** Current membership cycle; presence in this projection alone is not proof of a complete roster. */
public record RegisteredMember(String personId, String membershipId) {}
