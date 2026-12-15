package cn.jualn.miniapp.module.notify.service.plan;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class AdminNotificationPlanDetail {

    private Long id;
    private Integer sourceType;
    private Long sourceId;
    private Integer notifyType;
    private String title;
    private String content;
    private Integer scope;
    private String scene;
    private LocalDateTime sendAt;
    private Integer status;
    private Long createdBy;
    private LocalDateTime createdAt;
}
