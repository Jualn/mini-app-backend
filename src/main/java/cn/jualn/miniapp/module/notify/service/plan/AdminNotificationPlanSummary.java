package cn.jualn.miniapp.module.notify.service.plan;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class AdminNotificationPlanSummary {

    private Long pending;
    private Long scheduledToday;
    private Long sentToday;
    private Long systemBroadcasts;
}
