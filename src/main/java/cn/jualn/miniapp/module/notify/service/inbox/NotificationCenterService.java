package cn.jualn.miniapp.module.notify.service.inbox;

import java.util.List;

public interface NotificationCenterService {
    NotificationStream.Page list(NotificationStream.Query query);
    NotificationStream.Summary summary(String afterCursor);
    NotificationStream.Item get(String notificationId);
    NotificationStream.ReadResult batchRead(List<String> notificationIds);
    NotificationStream.ReadResult readThrough(String throughCursor);
}
