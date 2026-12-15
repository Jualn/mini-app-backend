package cn.jualn.miniapp.module.notify.web.inbox;

public record NotificationUnreadCountResponse(
        @com.fasterxml.jackson.databind.annotation.JsonSerialize(using=cn.jualn.miniapp.module.notify.web.NotificationCountSerializer.class)
        long unreadCount) { }
