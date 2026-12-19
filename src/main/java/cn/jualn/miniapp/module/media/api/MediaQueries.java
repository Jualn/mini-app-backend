package cn.jualn.miniapp.module.media.api;

import cn.jualn.miniapp.module.media.model.MediaType;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentMetadata;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentSummary;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentTarget;
import cn.jualn.miniapp.common.enums.TargetType;
import java.util.*;

/** Metadata facts for callers that already own subject authorization. */
public interface MediaQueries {
    List<AttachmentMetadata> listAttachments(TargetType targetType, Long targetId);
    List<AttachmentMetadata> listLinkedAttachments(TargetType targetType, Long targetId);
    AttachmentMetadata getAttachment(Long attachmentId);
    Map<Long, AttachmentMetadata> batchGetAttachments(Collection<Long> attachmentIds);
    List<AttachmentMetadata> requireArticleAttachments(Map<Long,String> references);
    List<AttachmentTarget> listAttachmentTargets(Long attachmentId);
    List<AttachmentMetadata> listAttachments(MediaType mediaType, TargetType targetType, Long targetId);
    List<AttachmentSummary> listSimpleAttachments(TargetType targetType, Long targetId);
    Map<Long, List<AttachmentSummary>> batchListSimpleAttachments(TargetType targetType, Collection<Long> targetIds);
}
