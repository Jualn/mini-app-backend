package cn.jualn.miniapp.module.publicevent.service.subscription;

import java.time.LocalDateTime;

public record SubscriptionState(boolean subscribed, LocalDateTime subscribedAt) {
}
