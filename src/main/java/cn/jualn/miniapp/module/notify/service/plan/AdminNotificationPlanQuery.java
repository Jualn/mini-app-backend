package cn.jualn.miniapp.module.notify.service.plan;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class AdminNotificationPlanQuery {

    private String keyword;
    private Integer status;
    private Integer sourceType;
    private Integer scope;
    private String cursor;
    private Integer pageSize;
}
