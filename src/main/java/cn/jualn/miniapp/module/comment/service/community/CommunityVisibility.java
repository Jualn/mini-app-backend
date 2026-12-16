package cn.jualn.miniapp.module.comment.service.community;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.comment.entity.Comment;
import cn.jualn.miniapp.module.comment.mapper.CommunityCommentMapper;
import cn.jualn.miniapp.module.comment.model.CommentStatus;
import cn.jualn.miniapp.module.post.service.access.PostPublicAccess;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Read-side facts for a community submission and its public thread, not a write authorization. */
@Component
@RequiredArgsConstructor
public final class CommunityVisibility {
    private final CommunityCommentMapper comments;
    private final PostPublicAccess posts;

    static ContractProblemException missing() {
        return ContractProblemException.notFound("评论不存在");
    }

    boolean formal(Comment comment) {
        return comment.getParentId() == null && posts.isQa(comment.getTargetId());
    }

    String kind(Comment comment) {
        return kind(comment, posts.isQa(comment.getTargetId()));
    }

    static String kind(Comment comment, boolean qa) {
        if (!qa) return null;
        return comment.getParentId() == null ? "MENTOR_ANSWER" : "DISCUSSION";
    }

    boolean visible(Comment comment) {
        if (comment.getDeletedAt() != null || comment.getStatus() != 1) return false;
        try {
            posts.require(comment.getTargetId(), false);
        } catch (ContractProblemException unavailable) {
            return false;
        }
        if (comment.getParentId() == null) return true;
        var root = comments.get(comment.getParentId());
        if (root == null) return false;
        return root.getStatus() == 1 && root.getDeletedAt() == null
                || Set.of(CommentStatus.USER_DELETED.getCode(), CommentStatus.ADMIN_DELETED.getCode())
                        .contains(root.getStatus()) && Boolean.TRUE.equals(comment.getCommunityThread());
    }
}
