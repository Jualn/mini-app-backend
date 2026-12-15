package cn.jualn.miniapp.module.audit.api;

import cn.jualn.miniapp.module.audit.model.AuditScene;
import cn.jualn.miniapp.module.media.enums.MediaType;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReserveAuditCommand {

    private AuditScene auditScene;

    private Long targetId;
    /** Only Article's trusted admin orchestration supplies this; never mapped from a client request. */
    private Long authenticatedActorAccountId;
    private boolean manualOnly;

    /**
     * 文本内容。为空则不预占文本审核记录。
     */
    private String textContent;

    /**
     * 媒体审核项。为空则不预占媒体审核记录。
     */
    private List<MediaItem> mediaItems;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class MediaItem {
        private MediaType mediaType;
        private String mediaUrl;
    }
}
