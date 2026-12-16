package cn.jualn.miniapp.module.notify.model;

import java.util.Set;

public enum NotificationChannel {
    IN_APP,
    WECHAT_MINI_PROGRAM,
    WECHAT_OFFICIAL_ACCOUNT;

    /** V1 preference in the absence of a user override, not a channel capability. */
    public static final Set<NotificationChannel> ENABLED_BY_DEFAULT = Set.of(IN_APP);
}
