package cn.jualn.miniapp.module.notify.service.preference;

import cn.jualn.miniapp.module.notify.model.NotificationCategory;
import cn.jualn.miniapp.module.notify.model.NotificationChannel;
import java.util.List;

public record NotificationPreferenceSettings(String defaultVersion, List<Item> items,
                                             boolean notificationsEnabled, boolean wechatMiniProgramEnabled) {
    public NotificationPreferenceSettings(String version, List<Item> items) { this(version, items, true, true); }
    public record Item(String category, String channel, boolean enabled, String source) { }
    /** Null enabled resets the override; omitted HTTP values are rejected before conversion. */
    public record Change(NotificationCategory category, NotificationChannel channel, Boolean enabled) { }
    public record Patch(List<Change> changes, Boolean notificationsEnabled, Boolean wechatMiniProgramEnabled) {
        public Patch(List<Change> changes) { this(changes, null, null); }
    }
}
