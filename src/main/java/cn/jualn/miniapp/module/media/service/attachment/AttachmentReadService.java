package cn.jualn.miniapp.module.media.service.attachment;

import cn.jualn.miniapp.module.media.model.attachment.AttachmentMetadata;

/** Attachment reads combine metadata ownership with the subject owner's visibility policy. */
public interface AttachmentReadService {
    AttachmentMetadata getPublicAttachment(Long attachmentId);

    AttachmentMetadata getAdminAttachment(Long attachmentId);
}
