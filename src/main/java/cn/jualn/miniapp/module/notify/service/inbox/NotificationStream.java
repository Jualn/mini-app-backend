package cn.jualn.miniapp.module.notify.service.inbox;

import cn.jualn.miniapp.module.notify.model.NotificationContent.*;

import cn.jualn.miniapp.module.notify.model.NotificationCategory;
import java.util.List;

/** Personal stream reads and read acknowledgements, distinct from persisted notification content. */
public final class NotificationStream {
    private NotificationStream() { }
    public record Query(String cursor, int pageSize, NotificationCategory category, String boxCategory, Boolean isRead) { }
    public record Item(String id, String category, String type, Presentation presentation, Actor actor,
                       Subject subject, Target target, String readAt, String createdAt) { }
    public record Preview(String id, String type, String title, String body, Target target, String createdAt) { }
    public record Page(List<Item> items, String nextCursor, boolean hasMore, String headCursor) { }
    public record Summary(int unreadCount, String headCursor, int newCount, Preview latestNewNotification) { }
    public record ReadResult(int changedCount, int unreadCount) { }
}
