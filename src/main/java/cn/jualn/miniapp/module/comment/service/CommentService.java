package cn.jualn.miniapp.module.comment.service;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.module.comment.bo.CommentCreateBO;
import java.time.OffsetDateTime;

/**
 * Author-facing creation/deletion; public reads and moderation are separate capabilities.
 */
public interface CommentService {
    Long createComment(CommentCreateBO command);

    AcceptedComment acceptComment(CommentCreateBO command);

    void removeComment(Long commentId);

    record AcceptedComment(Long id, TargetType targetType, Long targetId, Long parentId, OffsetDateTime acceptedAt) { }
}
