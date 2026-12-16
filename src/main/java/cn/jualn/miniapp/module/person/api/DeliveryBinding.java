package cn.jualn.miniapp.module.person.api;

/** Person-to-account delivery proof. Unverified evidence does not expose an account. */
public record DeliveryBinding(String status, Long userId, String bindingId) {}
