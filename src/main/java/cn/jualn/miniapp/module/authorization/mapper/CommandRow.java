package cn.jualn.miniapp.module.authorization.mapper;

import java.time.LocalDateTime;
import lombok.Data;

@Data
public class CommandRow {
    private String id;
    private long actor;
    private String operation;
    private String target;
    private String commandKey;
    private String fingerprint;
    private String requestJson;
    private String resultJson;
    private String auditJson;
    private LocalDateTime occurredAt;
}
