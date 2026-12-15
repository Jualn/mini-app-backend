package cn.jualn.miniapp.module.notify.web.personal;

import java.util.List;

public record ChannelCapabilitiesResponse(String evaluatedAt, List<Item> items) {
    public record Item(String category, String notificationType, String channel, boolean available,
                       String permission, List<String> unavailableReasons) {}
}
