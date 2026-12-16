package cn.jualn.miniapp.module.publicevent.web.home;

import java.time.OffsetDateTime;
import java.util.List;

public record HomePublicMatterRemindersResponse(
        OffsetDateTime evaluatedAt,
        String source,
        List<Item> items) {

    public HomePublicMatterRemindersResponse {
        items = List.copyOf(items);
    }

    public record Item(
            String publicMatterId,
            String name,
            String nodeName,
            OffsetDateTime reminderAt) {
    }
}
