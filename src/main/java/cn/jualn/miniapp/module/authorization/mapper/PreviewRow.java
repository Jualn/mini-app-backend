package cn.jualn.miniapp.module.authorization.mapper;

import java.time.LocalDateTime;
import lombok.Data;

@Data
public class PreviewRow {
    private String id;
    private long actor;
    private String intentJson;
    private String snapshotHash;
    private LocalDateTime createdAt;
    private LocalDateTime expiresAt;
}
