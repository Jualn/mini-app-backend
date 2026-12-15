package cn.jualn.miniapp.module.notify.web.plan;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class AdminNotificationPlanPageResponse {

    private List<AdminNotificationPlanItemResponse> items;
    private AdminNotificationPlanSummaryResponse summary;
    private Boolean hasMore;
    private String nextCursor;
    private Integer pageSize;
}
