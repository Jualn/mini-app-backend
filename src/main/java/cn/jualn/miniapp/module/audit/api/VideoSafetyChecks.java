package cn.jualn.miniapp.module.audit.api;

import cn.jualn.miniapp.module.media.model.attachment.AttachmentMetadata;

/** Optional moderation: when enabled, publishing requires an exact resource-policy PASS. */
public interface VideoSafetyChecks {
    void reserve(long attachmentId,String objectKey,long sizeBytes,long operatorId);
    void requirePassed(AttachmentMetadata attachment,long operatorId);
}
