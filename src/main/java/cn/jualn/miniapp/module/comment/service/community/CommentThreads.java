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
        return PageResult.of(page.stream().map(this::root).toList(), more,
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
        return PageResult.of(page.stream().map(this::reply).toList(), more,
                more ? page.get(page.size() - 1).getId() : null);
    }

    public Context context(long post, long id) {
        requireCommunity(post);
        var node = comments.get(id);
        if (node == null || node.getTargetType() != 1 || !Objects.equals(node.getTargetId(), post)
                || !visibility.visible(node)) return new Context(post, "UNAVAILABLE", null, null, null);
        var root = node.getParentId() == null ? node : comments.get(node.getParentId());
        if (root == null) return new Context(post, "UNAVAILABLE", null, null, null);
        return new Context(post, "AVAILABLE", root(root), node.getParentId() == null ? null : reply(node),
                node.getParentId() == null ? null
                        : QueryBoundCursor.encode(node.getId().toString(), "thread/" + post + "/" + root.getId()));
    }

    private Root root(Comment c) {
        int count = Math.toIntExact(comments.replyCount(c.getTargetId(), c.getId()));
        var preview = comments.replies(c.getTargetId(), c.getId(), null, 2).stream().map(this::reply).toList();
        if (c.getDeletedAt() != null || c.getStatus() != 1)
            return new PlaceholderRoot(c.getId(), c.getStatus() == 3 ? "AUTHOR_DELETED" : "ADMIN_HIDDEN",
                    c.getCreatedAt(), count, preview, PostWritePermission.denied("NOT_AUTHORIZED"));
        return new VisibleRoot(c.getId(), Objects.toString(c.getContent(), ""), c.getImageUrl(),
                users.getSimpleInfo(c.getUserId()), c.getCreatedAt(),
                Math.toIntExact(counts.getLikeCount(TargetType.COMMENT, c.getId())),
                likes.isLiked(TargetType.COMMENT, c.getId()), count, preview, replyPermission(),
                "VISIBLE", visibility.kind(c), visibility.formal(c) ? mentorAnswers.getObject().attribution(c.getId()) : null);
    }

    private Reply reply(Comment c) {
        var target = comments.get(c.getReplyToCommentId() == null ? c.getParentId() : c.getReplyToCommentId());
        var replyTo = target != null && target.getStatus() == 1 && target.getDeletedAt() == null
                ? users.getSimpleInfo(target.getUserId()) : null;
        return new Reply(c.getId(), c.getParentId(), Objects.toString(c.getContent(), ""),
                users.getSimpleInfo(c.getUserId()), replyTo, c.getReplyToCommentId(), c.getCreatedAt(),
                Math.toIntExact(counts.getLikeCount(TargetType.COMMENT, c.getId())),
                likes.isLiked(TargetType.COMMENT, c.getId()), replyPermission(), visibility.kind(c));
    }

    private PostWritePermission replyPermission() {
        return PostWritePermission.community(accounts.canWriteCommunityContent(UserContext.getUserId()));
    }

    private void requireCommunity(long id) {
        if (!PostType.isCommunityCode(posts.require(id, false).postType())) throw CommunityVisibility.missing();
    }
}
