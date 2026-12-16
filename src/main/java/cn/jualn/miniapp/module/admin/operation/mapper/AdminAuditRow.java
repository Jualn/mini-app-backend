package cn.jualn.miniapp.module.admin.operation.mapper;

import java.time.LocalDateTime;
import lombok.Data;

/** Persistence projection for admin_audit_record. Never returned directly by HTTP. */
@Data
public class AdminAuditRow {
    private long sequence;
    private String id;
    private String kind;
    private String source;
    private String operation;
    private String actorUser;
    private String targetUser;
    private String targetPerson;
    private String targetType;
    private String targetId;
    private String result;
    private LocalDateTime recordedAt;
    private String payload;
}
