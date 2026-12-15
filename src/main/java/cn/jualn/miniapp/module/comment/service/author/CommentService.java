package cn.jualn.miniapp.module.comment.service.author;

import cn.jualn.miniapp.common.enums.TargetType;
import java.time.OffsetDateTime;

/**
 * Author-facing creation/deletion; public reads and moderation are separate capabilities.
 */
public interface CommentService {
    Long createComment(CreateCommentCommand command);

    AcceptedComment acceptComment(CreateCommentCommand command);

    void removeComment(Long commentId);

    record AcceptedComment(Long id, TargetType targetType, Long targetId, Long parentId, OffsetDateTime acceptedAt) { }
}
