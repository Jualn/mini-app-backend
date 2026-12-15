package cn.jualn.miniapp.module.activity.web.management;

import cn.jualn.miniapp.module.media.api.attachment.AdminAttachmentQueryResponse;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record AdminActivityDetailResourceVO(
        String activityId,
        AdminActivityDraftResponse draft,
        String publishStatus,
        String lifecycleStatus,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        OffsetDateTime publishedAt,
        String formVersion,
        AdminAttachmentQueryResponse.Projection attachmentDetails, OffsetDateTime deletedAt, String deletedBy,
        String serviceItemId, java.util.List<java.util.Map<String,String>> sessionBindings) {
    public AdminActivityDetailResourceVO(String activityId, AdminActivityDraftResponse draft, String publishStatus,
            String lifecycleStatus, OffsetDateTime createdAt, OffsetDateTime updatedAt, OffsetDateTime publishedAt, String formVersion) {
        this(activityId, draft, publishStatus, lifecycleStatus, createdAt, updatedAt, publishedAt, formVersion, null, null, null, null, null);
    }
    public AdminActivityDetailResourceVO withParticipation(String item, java.util.List<java.util.Map<String,String>> bindings) {
        return new AdminActivityDetailResourceVO(activityId,draft,publishStatus,lifecycleStatus,createdAt,updatedAt,publishedAt,
                formVersion,attachmentDetails,deletedAt,deletedBy,item,bindings);
    }
    public AdminActivityDetailResourceVO withDeletion(OffsetDateTime at, String actor) {
        return new AdminActivityDetailResourceVO(activityId, draft, publishStatus, lifecycleStatus, createdAt, updatedAt, publishedAt, formVersion, attachmentDetails, at, actor, serviceItemId, sessionBindings);
    }
    public AdminActivityDetailResourceVO withAttachmentDetails(AdminAttachmentQueryResponse.Projection details) {
        return new AdminActivityDetailResourceVO(activityId, draft, publishStatus, lifecycleStatus, createdAt, updatedAt, publishedAt, formVersion, details, deletedAt, deletedBy, serviceItemId, sessionBindings);
    }
}
