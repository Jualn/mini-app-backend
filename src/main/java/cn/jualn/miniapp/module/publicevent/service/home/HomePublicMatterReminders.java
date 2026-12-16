package cn.jualn.miniapp.module.publicevent.service.home;

import java.time.OffsetDateTime;
import java.util.List;

public record HomePublicMatterReminders(
        OffsetDateTime evaluatedAt,
        Source source,
        List<Item> items) {

    public HomePublicMatterReminders {
        items = List.copyOf(items);
    }

    public enum Source {
        SUBSCRIPTIONS,
        DEFAULT
    }

    public record Item(
            Long publicMatterId,
            String name,
            String nodeName,
            OffsetDateTime reminderAt) {
    }
}
