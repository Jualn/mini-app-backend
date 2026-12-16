package cn.jualn.miniapp.module.publicevent.service.management;

import java.time.LocalDateTime;
import java.util.List;
import lombok.Builder;

@Builder
public record AdminPublicEventPage(List<Summary> items, Integer page, Integer pageSize, Long totalItems) {
    public record Summary(Long id, String title, Integer publishStatus, Integer lifecycleStatus, LocalDateTime updatedAt) {}
}
