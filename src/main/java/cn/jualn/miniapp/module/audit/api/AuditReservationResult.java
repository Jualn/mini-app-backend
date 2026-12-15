package cn.jualn.miniapp.module.audit.api;

import cn.jualn.miniapp.module.media.enums.MediaType;
import java.util.Collections;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuditReservationResult {

    private Long textAuditLogId;
    private Long manualTaskId;
    @Builder.Default
    private List<Long> textAuditLogIds = Collections.emptyList();

    @Builder.Default
    private List<MediaItem> mediaItems = Collections.emptyList();

    public boolean hasAuditTask() {
        return manualTaskId != null || textAuditLogId != null || (mediaItems != null && !mediaItems.isEmpty());
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class MediaItem {
        private Long auditLogId;
        private MediaType mediaType;
        private String mediaUrl;
    }
}
