package cn.jualn.miniapp.module.publicevent.web.management;

import cn.jualn.miniapp.module.media.api.attachment.AdminAttachmentQueryResponse;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record AdminPublicEventDetailResourceVO(
        String publicEventId,
        AdminPublicEventDraftResourceVO draft,
        String publishStatus,
        String lifecycleStatus,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        OffsetDateTime publishedAt,
        AdminAttachmentQueryResponse.Projection attachmentDetails) {
    public AdminPublicEventDetailResourceVO(String publicEventId, AdminPublicEventDraftResourceVO draft, String publishStatus,
            String lifecycleStatus, OffsetDateTime createdAt, OffsetDateTime updatedAt, OffsetDateTime publishedAt) {
        this(publicEventId, draft, publishStatus, lifecycleStatus, createdAt, updatedAt, publishedAt, null);
    }
    public AdminPublicEventDetailResourceVO withAttachmentDetails(AdminAttachmentQueryResponse.Projection details) {
        return new AdminPublicEventDetailResourceVO(publicEventId, draft, publishStatus, lifecycleStatus, createdAt, updatedAt, publishedAt, details);
    }
}
