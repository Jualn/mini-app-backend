package cn.jualn.miniapp.module.publicevent.mapper;

import java.time.LocalDateTime;
import lombok.Data;

@Data public class AdminPublicEventRow {
    private Long id;
    private String title;
    private Integer publishStatus;
    private Integer lifecycleStatus;
    private LocalDateTime updatedAt;
}
