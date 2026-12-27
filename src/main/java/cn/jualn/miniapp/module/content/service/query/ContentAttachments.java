package cn.jualn.miniapp.module.content.service.query;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.module.content.mapper.AdminContentDetailRow;
import cn.jualn.miniapp.module.content.model.AdminContentType;
import cn.jualn.miniapp.module.media.api.MediaQueries;
import cn.jualn.miniapp.module.media.api.growth.GrowthMedia;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentMetadata;
import cn.jualn.miniapp.module.media.service.delivery.MediaDeliveryUrls;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** Resolve management previews after subject authorization; growth media uses the owner's retained files. */
@Component
@RequiredArgsConstructor
class ContentAttachments {
    private final MediaQueries mediaService;
    private final ObjectProvider<MediaDeliveryUrls> deliveryUrls;

    private String previewUrl(String url) {
        return url != null && url.contains(MediaDeliveryUrls.PATH) ? deliveryUrls.getObject().adminVariant(url) : url;
    }

    List<GrowthMedia.File> growthPreviews(List<GrowthMedia.File> files) {
        return files.stream().map(file -> new GrowthMedia.File(file.mediaId(), file.kind(), file.originalName(),
                file.contentType(), file.sizeBytes(), file.safety(), deliveryUrls.getObject().adminVariant(file.contentUrl()),
                file.unboundExpiresAt())).toList();
    }

    List<AdminContentDetail.Attachment> attachments(
            AdminContentType type,
            AdminContentDetailRow row) {
        if (type == AdminContentType.POST) {
            if (row.getDeletedAt() != null) {
                // The owning management read has already authorized the exact retained post. The ordinary
                // attachment listing asserts a live subject and must keep doing so for its other callers.
                return retainedPostAttachments(row.getId());
            }
            return mediaService.listAttachments(TargetType.POST, row.getId()).stream()
                    .map(this::toAttachment)
                    .toList();
        }
        if (!StringUtils.hasText(row.getImageUrl())) {
            return List.of();
        }
        AdminContentDetail.Attachment attachment = new AdminContentDetail.Attachment();
        attachment.setId("comment-" + row.getId() + "-image");
        attachment.setType("image");
        attachment.setName("评论图片");
        attachment.setUrl(previewUrl(row.getImageUrl()));
        return List.of(attachment);
    }

    private List<AdminContentDetail.Attachment> retainedPostAttachments(long postId) {
        var links = mediaService.batchListSimpleAttachments(TargetType.POST, List.of(postId))
                .getOrDefault(postId, List.of());
        var ids = links.stream().filter(link -> Objects.equals(link.getTargetId(), postId))
                .map(link -> link.getId()).filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) return List.of();
        var metadata = mediaService.batchGetAttachments(ids);
        return ids.stream().map(metadata::get).filter(Objects::nonNull)
                .filter(media -> Objects.equals(media.getTargetType(), TargetType.POST.getCode())
                        && Objects.equals(media.getTargetId(), postId)
                        && Boolean.FALSE.equals(media.getDeleted()) && !"CANDIDATE".equals(media.getRetention()))
                // Never newly disclose an uncontrolled legacy URL on a deleted post. The controlled
                // download still checks retained binding, current admin permissions and the file's state.
                .filter(media -> media.getUrl() != null && media.getUrl().contains(MediaDeliveryUrls.PATH)
                        && deliveryUrls.getObject().fileId(media.getUrl()) != null)
                .map(this::toAttachment).toList();
    }

    private AdminContentDetail.Attachment toAttachment(AttachmentMetadata media) {
        AdminContentDetail.Attachment attachment = new AdminContentDetail.Attachment();
        attachment.setId(media.getId().toString());
        attachment.setType(media.getType() == null
                ? "unknown"
                : media.getType().name().toLowerCase());
        attachment.setName(StringUtils.hasText(media.getOriginalName())
                ? media.getOriginalName()
                : "附件 " + media.getId());
        attachment.setUrl(previewUrl(media.getUrl()));
        return attachment;
    }
}
