package cn.jualn.miniapp.module.notify.web.inbox;

import cn.jualn.miniapp.module.notify.service.inbox.NotificationStream;

import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface NotificationCenterConverter {
    NotificationStream.Query query(NotificationListRequest query);
    NotificationItemResponse item(NotificationStream.Item item);
    NotificationListResponse page(NotificationStream.Page page);
    NotificationSummaryResponse summary(NotificationStream.Summary summary);
    NotificationReadResponse read(NotificationStream.ReadResult read);
}
