package cn.jualn.miniapp.module.notify.web.inbox;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record NotificationListResponse(List<NotificationItemResponse> items,
                                 String nextCursor, String headCursor) { }
