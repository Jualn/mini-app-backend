package cn.jualn.miniapp.module.notify.web.plan;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class AdminNotificationPlanSummaryResponse {

    private Long pending;
    private Long scheduledToday;
    private Long sentToday;
    private Long systemBroadcasts;
}
