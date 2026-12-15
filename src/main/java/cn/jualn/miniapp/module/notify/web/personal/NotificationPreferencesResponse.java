package cn.jualn.miniapp.module.notify.web.personal;

import java.util.List;

public record NotificationPreferencesResponse(String defaultVersion, List<Item> items) {
    public record Item(String category, String channel, boolean enabled, String source) {}
}
