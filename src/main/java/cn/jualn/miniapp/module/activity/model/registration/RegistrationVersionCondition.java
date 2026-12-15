package cn.jualn.miniapp.module.activity.model.registration;

/** Identity and revision observed by the caller; independent of HTTP header syntax. */
public record RegistrationVersionCondition(long registrationId, long version) {
}
