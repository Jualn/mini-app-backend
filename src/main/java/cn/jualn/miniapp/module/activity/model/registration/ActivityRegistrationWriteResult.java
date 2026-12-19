package cn.jualn.miniapp.module.activity.model.registration;

/** Result distinguishes first creation (201) from restoration (200). */
public record ActivityRegistrationWriteResult(ActivityRegistrationDetails registration, boolean created) {
}
