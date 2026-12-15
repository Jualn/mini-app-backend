package cn.jualn.miniapp.module.notify.web.inbox;

import com.fasterxml.jackson.annotation.JsonInclude;

public record NotificationSummaryResponse(int unreadCount, String headCursor, int newCount, Preview latestNewNotification) {
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Preview(String id, String type, String title, String body,
                          NotificationItemResponse.Target target, String createdAt) { }
}
