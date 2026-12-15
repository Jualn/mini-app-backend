package cn.jualn.miniapp.module.activity.model.notification;

import java.time.LocalDateTime;

public record ActivitySubscriptionBO(boolean subscribed, LocalDateTime subscribedAt) {
}
