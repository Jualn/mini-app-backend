package cn.jualn.miniapp.module.activity.model.notification;

import java.time.LocalDateTime;

public record ActivitySubscription(boolean subscribed, LocalDateTime subscribedAt) {
}
