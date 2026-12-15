package cn.jualn.miniapp.module.notify.service.capability;

import java.time.OffsetDateTime;
import java.util.List;

public record ChannelCapabilities(OffsetDateTime evaluatedAt, List<Item> items) {
    public record Item(String category, String notificationType, String channel, boolean available,
                       String permission, List<String> unavailableReasons) { }
}
