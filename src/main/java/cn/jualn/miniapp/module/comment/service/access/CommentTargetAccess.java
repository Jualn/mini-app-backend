package cn.jualn.miniapp.module.comment.service.access;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.activity.service.query.ActivityPublicAccess;
import cn.jualn.miniapp.module.article.service.interaction.ArticleInteractions;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.comment.entity.Comment;
import cn.jualn.miniapp.module.comment.mapper.CommentMapper;
import cn.jualn.miniapp.module.comment.model.CommentStatus;
import cn.jualn.miniapp.module.post.PostProblems;
import cn.jualn.miniapp.module.post.service.access.PostPublicAccess;
import cn.jualn.miniapp.module.publicevent.service.query.PublicEventPublicAccess;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class CommentTargetAccess {
    private final CommentMapper comments;
    private final ArticleInteractions articles;
    private final PostPublicAccess posts;
    private final ActivityPublicAccess activities;
    private final PublicEventPublicAccess events;
    private final cn.jualn.miniapp.module.comment.mapper.CommunityCommentMapper community;

    /**
     * Dispatches only supported interaction subjects; their owners decide visibility.
     */
    public void requireSubject(TargetType type, Long id, boolean mutation) {
        if (type == null || id == null)
            throw ContractProblemException.badRequest("请求参数错误");
        switch (type) {
            case POST -> posts.require(id, mutation);
            case ACTIVITY -> activities.require(id, mutation);
            case EXAM -> events.require(id, mutation);
            case ARTICLE -> {
                if (mutation) articles.lockInteraction(id, false);
                else articles.assertPublic(id);
            }
            default ->
                    throw ContractProblemException.badRequest("无效的目标类型");
        }
    }

    /**
     * A comment ID alone grants no access: verify its actual subject and root thread.
     */
    public void requirePublic(long commentId, boolean mutation) {
        Comment comment = comments.selectInteractionTarget(commentId);
        requireVisible(comment);
        TargetType type = TargetType.fromCode(comment.getTargetType());
        if (type == TargetType.ARTICLE) {
            requireArticle(commentId, mutation);
            return;
        }
        requireSubject(type, comment.getTargetId(), mutation);
        if (comment.getParentId() != null) {
            Comment parent = mutation ? (type==TargetType.POST && posts.isNormal(comment.getTargetId()) ? community.lock(comment.getParentId()) : comments.lockReplyTarget(comment.getParentId())) : comments.selectInteractionTarget(comment.getParentId());
            if(!(type==TargetType.POST && posts.isNormal(comment.getTargetId()) && Boolean.TRUE.equals(comment.getCommunityThread()) && parent!=null && placeholder(parent))) requireVisible(parent);
            if (parent.getParentId() != null || !Objects.equals(parent.getTargetId(), comment.getTargetId())
                    || !Objects.equals(parent.getTargetType(), comment.getTargetType()))
                throw unavailable();
        }
        if (mutation) {
            comment = comments.lockReplyTarget(commentId);
            requireVisible(comment);
        }
    }

    public Long articleId(long commentId) {
        var c = comments.articleCommentIncludingDeleted(commentId);
        return c != null && Integer.valueOf(TargetType.ARTICLE.getCode()).equals(c.getTargetType()) ? c.getTargetId() : null;
    }

    public void requireArticle(long commentId, boolean lock) {
        Comment c = requireComment(comments.articleCommentIncludingDeleted(commentId));
        if (!Integer.valueOf(TargetType.ARTICLE.getCode()).equals(c.getTargetType())) throw unavailable();
        if (lock) {
            articles.lockInteraction(c.getTargetId(), false);
            if (c.getParentId() != null) requireVisible(comments.lockArticleComment(c.getParentId()));
            c = comments.lockArticleComment(commentId);
        } else {
            articles.assertPublic(c.getTargetId());
            if (c.getParentId() != null) requireVisible(comments.articleCommentIncludingDeleted(c.getParentId()));
        }
        requireVisible(c);
    }

    public static ContractProblemException unavailable() {
        return ContractProblemException.notFound("Resource is unavailable");
    }

    private static Comment requireComment(Comment comment) {
        if (comment == null) throw unavailable();
        return comment;
    }

    private void requireVisible(Comment c) {
        if (c == null || c.getDeletedAt() != null || !Integer.valueOf(1).equals(c.getStatus()))
            throw unavailable();
    }

    private static boolean placeholder(Comment root) {
        return java.util.Set.of(CommentStatus.USER_DELETED.getCode(), CommentStatus.ADMIN_DELETED.getCode())
                .contains(root.getStatus());
    }

    public Comment requireReplyRoot(Long parentId, TargetType targetType, Long targetId) { return requireReplyRoot(parentId,targetType,targetId,false); }

    public Comment requireReplyRoot(Long parentId, TargetType targetType, Long targetId, boolean allowPlaceholder) {
        if (parentId == null)
            throw PostProblems.invalid("parentId", "REQUIRED", "Root comment is required");
        Comment parent = allowPlaceholder ? community.lock(parentId) : comments.lockReplyTarget(parentId);
        if (parent == null)
            throw ContractProblemException.notFound("评论不存在");
        if (parent.getParentId() != null) {
            throw ContractProblemException.badRequest("仅支持二级回复");
        }
        if (!Objects.equals(parent.getTargetType(), targetType.getCode())
                || !Objects.equals(parent.getTargetId(), targetId)) {
            throw ContractProblemException.badRequest("父评论不属于该目标");
        }
        // A removed community root may anchor a reply, but pending/rejected roots never grant access.
        if (!Objects.equals(parent.getStatus(), CommentStatus.NORMAL.getCode()) && !(allowPlaceholder && placeholder(parent))) {
            throw ContractProblemException.badRequest("父评论不可回复");
        }
        return parent;
    }

    public boolean isQaPostComment(long id) {var c=community.get(id);return c!=null && c.getTargetType()==1 && posts.isQa(c.getTargetId());}
    public boolean isNormalPost(long id) { return posts.isNormal(id); }
    public void requireGrowthIfAny(TargetType type,long id){if(type==TargetType.POST && posts.isGrowth(id))posts.require(id,false);if(type==TargetType.COMMENT){var c=community.get(id);if(c!=null && c.getTargetType()==1 && posts.isGrowth(c.getTargetId()))posts.require(c.getTargetId(),false);}}
    public boolean isNormalPostComment(long id) { var c=community.get(id); return c!=null && c.getTargetType()==1 && posts.isNormal(c.getTargetId()); }
    public void lockForRemoval(long id) { var c=community.get(id); if(c==null)return; if(c.getTargetType()==1)posts.lockForTransition(c.getTargetId()); if(c.getParentId()!=null)community.lock(c.getParentId()); community.lock(id); }

    public static String namespace(Integer code) {
        var type = TargetType.fromCode(code);
        if (type != TargetType.POST && type != TargetType.ACTIVITY && type != TargetType.EXAM && type != TargetType.ARTICLE)
            throw ContractProblemException.forbidden("无权限访问");
        return CurrentAuthorization.namespace(type);
    }
}
