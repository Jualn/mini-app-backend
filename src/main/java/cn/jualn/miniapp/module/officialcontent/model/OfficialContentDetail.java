package cn.jualn.miniapp.module.officialcontent.model;

import cn.jualn.miniapp.module.media.model.attachment.AttachmentMetadata;
import cn.jualn.miniapp.module.officialcontent.entity.OfficialContent;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

public record OfficialContentDetail(Long id, String title, String summary, String body, String publisher,
        String category, String publishStatus, LocalDateTime publishedAt, long revision,
        List<AttachmentMetadata> images, AttachmentMetadata video) {
    public static OfficialContentDetail from(OfficialContent entity, List<AttachmentMetadata> attachments) {
        var images = attachments.stream().filter(v -> !Objects.equals(v.getId(), entity.getVideoAttachmentId())).toList();
        var video = attachments.stream().filter(v -> Objects.equals(v.getId(), entity.getVideoAttachmentId())).findFirst().orElse(null);
        return new OfficialContentDetail(entity.getId(), entity.getTitle(), entity.getSummary(), entity.getBody(), entity.getPublisher(),
                entity.getCategory(), entity.getPublishStatus(), entity.getPublishedAt(), entity.getRevision(), images, video);
    }
}
