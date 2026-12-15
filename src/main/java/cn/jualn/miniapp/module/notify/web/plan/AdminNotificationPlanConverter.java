package cn.jualn.miniapp.module.notify.web.plan;

import cn.jualn.miniapp.module.notify.service.plan.AdminNotificationPlanDetail;
import cn.jualn.miniapp.module.notify.service.plan.AdminNotificationPlanPage;
import cn.jualn.miniapp.module.notify.service.plan.AdminNotificationPlanQuery;
import org.springframework.stereotype.Component;

@Component
public class AdminNotificationPlanConverter {

    public AdminNotificationPlanQuery toQuery(AdminNotificationPlanRequest query) {
        return AdminNotificationPlanQuery.builder()
                .keyword(trimToNull(query.getKeyword()))
                .status(toStatus(query.getStatus()))
                .sourceType(toSourceType(query.getSourceType()))
                .scope(toScope(query.getScope()))
                .cursor(query.getCursor())
                .pageSize(query.getPageSize())
                .build();
    }

    public AdminNotificationPlanPageResponse pageResponse(AdminNotificationPlanPage page) {
        return AdminNotificationPlanPageResponse.builder()
                .items(page.getItems().stream().map(this::itemResponse).toList())
                .summary(AdminNotificationPlanSummaryResponse.builder()
                        .pending(page.getSummary().getPending())
                        .scheduledToday(page.getSummary().getScheduledToday())
                        .sentToday(page.getSummary().getSentToday())
                        .systemBroadcasts(page.getSummary().getSystemBroadcasts())
                        .build())
                .hasMore(page.getHasMore())
                .nextCursor(page.getNextCursor())
                .pageSize(page.getPageSize())
                .build();
    }

    public AdminNotificationPlanItemResponse itemResponse(AdminNotificationPlanDetail item) {
        return AdminNotificationPlanItemResponse.builder()
                .id(item.getId().toString())
                .sourceType(item.getSourceType())
                .sourceId(item.getSourceId() == null ? null : item.getSourceId().toString())
                .notifyType(item.getNotifyType())
                .title(item.getTitle())
                .content(item.getContent())
                .scope(item.getScope())
                .scene(item.getScene())
                .sendAt(item.getSendAt())
                .status(item.getStatus())
                .createdBy(item.getCreatedBy() == null ? null : item.getCreatedBy().toString())
                .createdAt(item.getCreatedAt())
                .build();
    }

    private Integer toStatus(String value) {
        if (value == null) return null;
        return switch (value) {
            case "pending" -> 0;
            case "sent" -> 1;
            case "cancelled" -> 2;
            default -> null;
        };
    }

    private Integer toSourceType(String value) {
        if (value == null) return null;
        return switch (value) {
            case "activity" -> 1;
            case "exam" -> 2;
            case "system" -> 3;
            default -> null;
        };
    }

    private Integer toScope(String value) {
        if (value == null) return null;
        return "all".equals(value) ? 1 : 0;
    }

    private String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
