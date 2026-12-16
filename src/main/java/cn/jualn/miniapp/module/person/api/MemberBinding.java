package cn.jualn.miniapp.module.person.api;

/** Trusted account binding and a current membership cycle in one exact organization. */
public record MemberBinding(String personId, String bindingId, String membershipId) {}
