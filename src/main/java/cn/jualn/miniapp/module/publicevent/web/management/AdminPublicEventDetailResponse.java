package cn.jualn.miniapp.module.publicevent.web.management;

import cn.jualn.miniapp.module.media.api.attachment.AdminAttachmentQueryResponse;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record AdminPublicEventDetailResponse(
        String publicEventId,
        AdminPublicEventDraftResponse draft,
        String publishStatus,
        String lifecycleStatus,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        OffsetDateTime publishedAt,
        AdminAttachmentQueryResponse.Projection attachmentDetails) {
    public AdminPublicEventDetailResponse(String publicEventId, AdminPublicEventDraftResponse draft, String publishStatus,
            String lifecycleStatus, OffsetDateTime createdAt, OffsetDateTime updatedAt, OffsetDateTime publishedAt) {
        this(publicEventId, draft, publishStatus, lifecycleStatus, createdAt, updatedAt, publishedAt, null);
    }
    public AdminPublicEventDetailResponse withAttachmentDetails(AdminAttachmentQueryResponse.Projection details) {
        return new AdminPublicEventDetailResponse(publicEventId, draft, publishStatus, lifecycleStatus, createdAt, updatedAt, publishedAt, details);
    }
}
