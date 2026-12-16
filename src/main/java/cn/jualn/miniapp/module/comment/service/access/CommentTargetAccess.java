package cn.jualn.miniapp.module.comment.service.access;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.activity.service.query.ActivityPublicAccess;
import cn.jualn.miniapp.module.article.service.interaction.ArticleInteractions;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.comment.entity.Comment;
import cn.jualn.miniapp.module.comment.mapper.CommentMapper;
import cn.jualn.miniapp.module.comment.mapper.CommunityCommentMapper;
import cn.jualn.miniapp.module.comment.model.CommentStatus;
import cn.jualn.miniapp.module.post.PostProblems;
import cn.jualn.miniapp.module.post.api.PostCommentAccess;
import cn.jualn.miniapp.module.post.model.PostType;
import cn.jualn.miniapp.module.post.service.access.PostPublicAccess;
import cn.jualn.miniapp.module.publicevent.service.query.PublicEventPublicAccess;
import java.util.Collection;
import java.util.HashMap;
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
    private final CommunityCommentMapper community;

    /** 核验评论所属的真实主体；仅帖子返回本次核验取得的作者和类型，供答疑及占位规则使用。 */
    public PostCommentAccess requireSubject(TargetType type, Long id, boolean mutation) {
        if (type == null || id == null)
            throw ContractProblemException.badRequest("请求参数错误");
        switch (type) {
            case POST -> { return posts.require(id, mutation); }
            case ACTIVITY -> activities.require(id, mutation);
            case EXAM -> events.require(id, mutation);
            case ARTICLE -> {
                if (mutation) articles.lockInteraction(id, false);
                else articles.assertPublic(id);
            }
            default ->
                    throw ContractProblemException.badRequest("无效的目标类型");
        }
        return null;
    }

    /**
     * A comment ID alone grants no access: verify its actual subject and root thread.
     */
    public void requirePublic(long commentId, boolean mutation) {
        Comment comment = comments.selectInteractionTarget(commentId);
        requireVisible(comment);
        TargetType type = TargetType.fromCode(comment.getTargetType());
        if (type == TargetType.ARTICLE) {
            requireArticle(comment, mutation);
            return;
        }
        var post = requireSubject(type, comment.getTargetId(), mutation);
        if (comment.getParentId() != null) {
            boolean communityPost = post != null && PostType.isCommunityCode(post.postType());
            long parentId = comment.getParentId();
            Comment parent = !mutation ? comments.selectInteractionTarget(parentId)
                    : communityPost ? community.lock(parentId) : comments.lockReplyTarget(parentId);
            requireRoot(comment, parent, communityPost);
        }
        if (mutation) {
            requireLockedNode(comment, comments.lockReplyTarget(commentId));
        }
    }

    private record Subject(TargetType type, Long id) {}

    /** 本页去重只发生在此次调用内。按库中归属核对每个节点及其根，不能由列表参数指定归属。 */
    public void requirePublicPage(Collection<Long> ids) {
        if (ids.isEmpty()) return;
        var nodes = new HashMap<Long, Comment>();
        comments.selectInteractionTargets(ids).forEach(row -> nodes.put(row.getId(), row));
        var missingRoots = nodes.values().stream().map(Comment::getParentId)
                .filter(Objects::nonNull).filter(id -> !nodes.containsKey(id)).distinct().toList();
        if (!missingRoots.isEmpty()) {
            comments.selectInteractionTargets(missingRoots).forEach(row -> nodes.put(row.getId(), row));
        }
        var checked = new HashMap<Subject, Boolean>();
        for (Long id : ids) {
            Comment node = nodes.get(id);
            requireVisible(node);
            var subject = new Subject(TargetType.fromCode(node.getTargetType()), node.getTargetId());
            boolean communityPost = checked.computeIfAbsent(subject, key -> {
                var post = requireSubject(key.type(), key.id(), false);
                return post != null && PostType.isCommunityCode(post.postType());
            });
            if (node.getParentId() != null) requireRoot(node, nodes.get(node.getParentId()), communityPost);
        }
    }

    private static void requireRoot(Comment node, Comment root, boolean communityPost) {
        if (!CommentSubjectVisibility.sameRoot(node, root)) throw unavailable();
        if (communityPost && Boolean.TRUE.equals(node.getCommunityThread()) && placeholder(root)) return;
        requireVisible(root);
    }

    private static void requireLockedNode(Comment current, Comment locked) {
        requireVisible(locked);
        if (!Objects.equals(current.getTargetType(), locked.getTargetType())
                || !Objects.equals(current.getTargetId(), locked.getTargetId())
                || !Objects.equals(current.getParentId(), locked.getParentId())) throw unavailable();
    }

    public Long articleId(long commentId) {
        var c = comments.articleCommentIncludingDeleted(commentId);
        return c != null && Integer.valueOf(TargetType.ARTICLE.getCode()).equals(c.getTargetType()) ? c.getTargetId() : null;
    }

    public void requireArticle(long commentId, boolean lock) {
        Comment c = requireComment(comments.articleCommentIncludingDeleted(commentId));
        if (!Integer.valueOf(TargetType.ARTICLE.getCode()).equals(c.getTargetType())) throw unavailable();
        requireArticle(c, lock);
    }

    private void requireArticle(Comment c, boolean lock) {
        if (lock) {
            articles.lockInteraction(c.getTargetId(), false);
            if (c.getParentId() != null) requireRoot(c, comments.lockArticleComment(c.getParentId()), false);
            requireLockedNode(c, comments.lockArticleComment(c.getId()));
        } else {
            articles.assertPublic(c.getTargetId());
            if (c.getParentId() != null) requireRoot(c, comments.articleCommentIncludingDeleted(c.getParentId()), false);
            requireVisible(c);
        }
    }

    public static ContractProblemException unavailable() {
        return ContractProblemException.notFound("Resource is unavailable");
    }

    private static Comment requireComment(Comment comment) {
        if (comment == null) throw unavailable();
        return comment;
    }

    private static void requireVisible(Comment c) {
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
    public boolean isCommunityInteraction(long id) {
        var comment = community.get(id);
        return comment != null && Objects.equals(comment.getTargetType(), TargetType.POST.getCode())
                && posts.isCommunityInteraction(comment.getTargetId());
    }
    public boolean isNormalPostComment(long id) { var c=community.get(id); return c!=null && c.getTargetType()==1 && posts.isNormal(c.getTargetId()); }
    public void lockForRemoval(long id) { var c=community.get(id); if(c==null)return; if(c.getTargetType()==1)posts.lockForTransition(c.getTargetId()); if(c.getParentId()!=null)community.lock(c.getParentId()); community.lock(id); }

    public static String namespace(Integer code) {
        var type = TargetType.fromCode(code);
        if (type != TargetType.POST && type != TargetType.ACTIVITY && type != TargetType.EXAM && type != TargetType.ARTICLE)
            throw ContractProblemException.forbidden("无权限访问");
        return CurrentAuthorization.namespace(type);
    }
}
