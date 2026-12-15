package cn.jualn.miniapp.module.notify.api;

/** Current delivery evidence; a referenced but unavailable plan must not fall back to legacy data. */
public record NotificationDeliveryContext(Integer type, Integer targetType, Long targetId, Long userId,
                                     boolean planReferenced, ReminderPlanView plan) {
}
