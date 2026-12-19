package cn.jualn.miniapp.module.media.api.attachment;

import cn.jualn.miniapp.module.media.model.attachment.AdminAttachmentRead;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentMetadata;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.common.web.AdminQuery;
import java.util.Objects;
import org.springframework.stereotype.Component;

@Component
public class AttachmentConverter {
    public AdminAttachmentQueryResponse.Item toReadVO(
            AdminAttachmentRead value) {
        try {
            return new AdminAttachmentQueryResponse.Item(value.attachmentId().toString(), value.status(),
                    value.attachment() == null ? null : toVO(value.attachment()), value.problem());
        } catch (RuntimeException failure) {
            return new AdminAttachmentQueryResponse.Item(value.attachmentId().toString(), "ERROR", null,
                    AdminQuery.problem(failure));
        }
    }

    public AttachmentResponse toVO(AttachmentMetadata value) {
        boolean articleDocument = ("PDF".equals(value.getKind()) || "WORD".equals(value.getKind()))
                && value.getObjectKey() != null && value.getObjectKey().startsWith("article/retained/");
        return new AttachmentResponse(value.getId().toString(), value.getKind() != null ? value.getKind() :
                switch (Objects.requireNonNull(value.getType(), "attachment type")) {
                    case IMAGE -> "IMAGE";
                    case PDF -> "PDF";
                    case WORD -> "WORD";
                    case URL -> "LINK";
                    case VIDEO -> "VIDEO";
                }, value.getOriginalName() == null ? "attachment-" + value.getId() : value.getOriginalName(),
                value.getUrl(), "VIDEO".equals(value.getKind()) ? new AttachmentResponse.Playback(
                value.getContentType(), value.getWidth(), value.getHeight(), value.getDurationSeconds()) : null,
                value.getRetention() == null ? "FORMAL" : value.getRetention(),
                "CANDIDATE".equals(value.getRetention()) && value.getExpiresAt() != null
                        ? value.getExpiresAt().atZone(TimeConfig.BUSINESS_ZONE).toOffsetDateTime() : null,
                articleDocument ? value.getContentType() : null, articleDocument ? value.getSizeBytes() : null);
    }
}
