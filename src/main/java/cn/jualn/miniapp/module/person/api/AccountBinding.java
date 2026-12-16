package cn.jualn.miniapp.module.person.api;

/** Trusted account-to-Person binding, without any claim about membership or lifecycle. */
public record AccountBinding(String personId, String bindingId) {}
