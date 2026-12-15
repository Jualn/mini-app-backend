package cn.jualn.miniapp.module.media.api;

import cn.jualn.miniapp.module.media.enums.MediaType;
import cn.jualn.miniapp.module.media.bo.MediaAttachmentBO;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentSummary;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentTarget;
import cn.jualn.miniapp.common.enums.TargetType;
import java.util.*;

/** Metadata facts for callers that already own subject authorization. */
public interface MediaQueries {
    List<MediaAttachmentBO> listAttachments(TargetType targetType, Long targetId);
    List<MediaAttachmentBO> listLinkedAttachments(TargetType targetType, Long targetId);
    MediaAttachmentBO getAttachment(Long attachmentId);
    Map<Long, MediaAttachmentBO> batchGetAttachments(Collection<Long> attachmentIds);
    List<MediaAttachmentBO> requireArticleAttachments(Map<Long,String> references);
    List<AttachmentTarget> listAttachmentTargets(Long attachmentId);
    List<MediaAttachmentBO> listAttachments(MediaType mediaType, TargetType targetType, Long targetId);
    List<AttachmentSummary> listSimpleAttachments(TargetType targetType, Long targetId);
    Map<Long, List<AttachmentSummary>> batchListSimpleAttachments(TargetType targetType, Collection<Long> targetIds);
}
