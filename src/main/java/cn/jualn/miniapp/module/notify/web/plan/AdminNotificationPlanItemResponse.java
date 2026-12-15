package cn.jualn.miniapp.module.notify.web.plan;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class AdminNotificationPlanItemResponse {

    private String id;
    private Integer sourceType;
    private String sourceId;
    private Integer notifyType;
    private String title;
    private String content;
    private Integer scope;
    private String scene;
    private LocalDateTime sendAt;
    private Integer status;
    private String createdBy;
    private LocalDateTime createdAt;
}
