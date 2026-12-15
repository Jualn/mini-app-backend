package cn.jualn.miniapp.module.notify.service.plan;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class AdminNotificationPlanPage {

    private List<AdminNotificationPlanDetail> items;
    private AdminNotificationPlanSummary summary;
    private Boolean hasMore;
    private String nextCursor;
    private Integer pageSize;
}
