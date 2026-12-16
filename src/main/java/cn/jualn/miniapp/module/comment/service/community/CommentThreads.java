package cn.jualn.miniapp.module.comment.service.community;

import cn.jualn.miniapp.common.constant.UserContext;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.pagination.QueryBoundCursor;
import cn.jualn.miniapp.common.result.*;
import cn.jualn.miniapp.module.comment.entity.Comment;
import cn.jualn.miniapp.module.comment.mapper.CommunityCommentMapper;
import cn.jualn.miniapp.module.comment.service.community.CommentThread.*;
import cn.jualn.miniapp.module.comment.service.mentor.MentorAnswers;
import cn.jualn.miniapp.module.interact.service.count.InteractionCounts;
import cn.jualn.miniapp.module.interact.service.like.InteractionLikeQueries;
import cn.jualn.miniapp.module.post.api.CommunityPageLimits;
import cn.jualn.miniapp.module.post.model.PostType;
import cn.jualn.miniapp.module.post.model.PostWritePermission;
import cn.jualn.miniapp.module.post.service.access.PostPublicAccess;
import cn.jualn.miniapp.module.user.service.account.UserAccountService;
import cn.jualn.miniapp.module.user.service.profile.PublicProfiles;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class CommentThreads {
    private final CommunityCommentMapper comments;
    private final PostPublicAccess posts;
    private final UserAccountService accounts;
    private final PublicProfiles users;
    private final InteractionCounts counts;
    private final InteractionLikeQueries likes;
    private final org.springframework.beans.factory.ObjectProvider<MentorAnswers> mentorAnswers;
    private final CommunityVisibility visibility;

    public PageResult<Root> roots(long post, Long after, int size) {
        requireCommunity(post);
        CommunityPageLimits.size(size);
        var rows = comments.roots(post, after, size + 1);
        boolean more = rows.size() > size;
        var page = more ? rows.subList(0, size) : rows;
        var previews = new HashMap<Long, List<Comment>>();
        var nodes = new ArrayList<>(page);
        for (var root : page) {
            var replies = comments.replies(post, root.getId(), null, 2);
            previews.put(root.getId(), replies);
            nodes.addAll(replies);
        }
        var reactions = reactions(nodes);
        return PageResult.of(page.stream().map(c -> root(c, previews.get(c.getId()), reactions)).toList(), more,
                more ? page.get(page.size() - 1).getId() : null);
    }

    public PageResult<Reply> replies(long post, long root, Long after, int size, String cursor) {
        requireCommunity(post);
        CommunityPageLimits.size(size);
        var parent = comments.get(root);
        if (parent == null || parent.getParentId() != null || parent.getTargetType() != 1
                || !Objects.equals(parent.getTargetId(), post)
                || (!visibility.visible(parent) && comments.replyCount(post, root) == 0))
            throw CommunityVisibility.missing();
        if (cursor != null) {
            if (after != null) throw QueryBoundCursor.invalid();
            after = CommentPosition.parseId(QueryBoundCursor.decode(cursor, "thread/" + post + "/" + root));
        }
        var rows = comments.replies(post, root, after, size + 1);
        boolean more = rows.size() > size;
        var page = more ? rows.subList(0, size) : rows;
        var reactions = reactions(page);
        return PageResult.of(page.stream().map(c -> reply(c, reactions)).toList(), more,
                more ? page.get(page.size() - 1).getId() : null);
    }

    public Context context(long post, long id) {
        requireCommunity(post);
        var node = comments.get(id);
        if (node == null || node.getTargetType() != 1 || !Objects.equals(node.getTargetId(), post)
                || !visibility.visible(node)) return new Context(post, "UNAVAILABLE", null, null, null);
        var root = node.getParentId() == null ? node : comments.get(node.getParentId());
        if (root == null) return new Context(post, "UNAVAILABLE", null, null, null);
        var preview = comments.replies(post, root.getId(), null, 2);
        var nodes = new ArrayList<>(preview);
        nodes.add(root);
        nodes.add(node);
        var reactions = reactions(nodes);
        return new Context(post, "AVAILABLE", root(root, preview, reactions),
                node.getParentId() == null ? null : reply(node, reactions),
                node.getParentId() == null ? null
                        : QueryBoundCursor.encode(node.getId().toString(), "thread/" + post + "/" + root.getId()));
    }

    private record Reactions(Map<Long, Integer> counts, Map<Long, Boolean> liked) {}

    /** Deleted root placeholders are not interaction targets. Every other node still passes the owner guards. */
    private Reactions reactions(List<Comment> nodes) {
        var ids = nodes.stream()
                .filter(c -> c.getParentId() != null || (c.getDeletedAt() == null && c.getStatus() == 1))
                .map(Comment::getId).distinct().toList();
        if (ids.isEmpty()) return new Reactions(Map.of(), Map.of());
        return new Reactions(counts.batchGetLikeCount(TargetType.COMMENT, ids),
                likes.batchIsLiked(TargetType.COMMENT, ids));
    }

    private Root root(Comment c, List<Comment> replies, Reactions reactions) {
        int count = Math.toIntExact(comments.replyCount(c.getTargetId(), c.getId()));
        var preview = replies.stream().map(r -> reply(r, reactions)).toList();
        if (c.getDeletedAt() != null || c.getStatus() != 1)
            return new PlaceholderRoot(c.getId(), c.getStatus() == 3 ? "AUTHOR_DELETED" : "ADMIN_HIDDEN",
                    c.getCreatedAt(), count, preview, PostWritePermission.denied("NOT_AUTHORIZED"));
        return new VisibleRoot(c.getId(), Objects.toString(c.getContent(), ""), c.getImageUrl(),
                users.getSimpleInfo(c.getUserId()), c.getCreatedAt(),
                reactions.counts().getOrDefault(c.getId(), 0), reactions.liked().getOrDefault(c.getId(), false), count, preview, replyPermission(),
                "VISIBLE", visibility.kind(c), visibility.formal(c) ? mentorAnswers.getObject().attribution(c.getId()) : null);
    }

    private Reply reply(Comment c, Reactions reactions) {
        var target = comments.get(c.getReplyToCommentId() == null ? c.getParentId() : c.getReplyToCommentId());
        var replyTo = target != null && target.getStatus() == 1 && target.getDeletedAt() == null
                ? users.getSimpleInfo(target.getUserId()) : null;
        return new Reply(c.getId(), c.getParentId(), Objects.toString(c.getContent(), ""),
                users.getSimpleInfo(c.getUserId()), replyTo, c.getReplyToCommentId(), c.getCreatedAt(),
                reactions.counts().getOrDefault(c.getId(), 0), reactions.liked().getOrDefault(c.getId(), false), replyPermission(), visibility.kind(c));
    }

    private PostWritePermission replyPermission() {
        return PostWritePermission.community(accounts.canWriteCommunityContent(UserContext.getUserId()));
    }

    private void requireCommunity(long id) {
        if (!PostType.isCommunityCode(posts.require(id, false).postType())) throw CommunityVisibility.missing();
    }
}
