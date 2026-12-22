package cn.jualn.miniapp.module.comment.service.community;

import cn.jualn.miniapp.common.context.UserContext;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.pagination.QueryBoundCursor;
import cn.jualn.miniapp.common.result.*;
import cn.jualn.miniapp.module.comment.entity.Comment;
import cn.jualn.miniapp.module.comment.mapper.CommunityCommentMapper;
import cn.jualn.miniapp.module.comment.service.community.CommentThread.*;
import cn.jualn.miniapp.module.comment.service.mentor.MentorAnswers;
import cn.jualn.miniapp.module.interact.service.count.InteractionCounts;
import cn.jualn.miniapp.module.interact.service.count.InteractionCounts.PageLikes;
import cn.jualn.miniapp.module.post.api.CommunityPageLimits;
import cn.jualn.miniapp.module.post.model.PostType;
import cn.jualn.miniapp.module.post.model.PostWritePermission;
import cn.jualn.miniapp.module.post.service.access.PostPublicAccess;
import cn.jualn.miniapp.module.user.service.account.UserAccountService;
import cn.jualn.miniapp.module.user.service.profile.PublicProfiles;
import cn.jualn.miniapp.module.user.model.UserBrief;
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
    private final org.springframework.beans.factory.ObjectProvider<MentorAnswers> mentorAnswers;
    private final CommunityVisibility visibility;

    public PageResult<Root> roots(long post, Long after, int size) {
        boolean qa = requireCommunity(post);
        CommunityPageLimits.size(size);
        var rows = comments.roots(post, after, size + 1);
        boolean more = rows.size() > size;
        var page = more ? rows.subList(0, size) : rows;
        var roots = page.stream().map(Comment::getId).toList();
        var previews = new HashMap<Long, List<Comment>>();
        var totals = new HashMap<Long, Integer>();
        var nodes = new ArrayList<>(page);
        if (!roots.isEmpty()) {
            for (var reply : comments.previews(post, roots, 2)) {
                previews.computeIfAbsent(reply.getParentId(), ignored -> new ArrayList<>()).add(reply);
                nodes.add(reply);
            }
            for (var count : comments.replyCounts(post, roots)) {
                totals.put(count.rootId(), Math.toIntExact(count.total()));
            }
        }
        var facts = threadPage(post, qa, nodes);
        return PageResult.of(page.stream().map(c -> root(c, previews.getOrDefault(c.getId(), List.of()),
                        totals.getOrDefault(c.getId(), 0), facts)).toList(), more,
                more ? page.get(page.size() - 1).getId() : null);
    }

    public PageResult<Reply> replies(long post, long root, Long after, int size, String cursor) {
        boolean qa = requireCommunity(post);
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
        var facts = threadPage(post, qa, page);
        return PageResult.of(page.stream().map(c -> reply(c, facts)).toList(), more,
                more ? page.get(page.size() - 1).getId() : null);
    }

    public Context context(long post, long id) {
        boolean qa = requireCommunity(post);
        var node = comments.get(id);
        if (node == null || node.getTargetType() != 1 || !Objects.equals(node.getTargetId(), post)
                || !visibility.visible(node)) return new Context(post, "UNAVAILABLE", null, null, null);
        var root = node.getParentId() == null ? node : comments.get(node.getParentId());
        if (root == null) return new Context(post, "UNAVAILABLE", null, null, null);
        var preview = comments.replies(post, root.getId(), null, 2);
        var nodes = new ArrayList<>(preview);
        nodes.add(root);
        nodes.add(node);
        var facts = threadPage(post, qa, nodes);
        int count = Math.toIntExact(comments.replyCount(post, root.getId()));
        return new Context(post, "AVAILABLE", root(root, preview, count, facts),
                node.getParentId() == null ? null : reply(node, facts),
                node.getParentId() == null ? null
                        : QueryBoundCursor.encode(node.getId().toString(), "thread/" + post + "/" + root.getId()));
    }

    private record ThreadPage(boolean qa, PageLikes reactions, Map<Long, UserBrief> authors, Map<Long, Long> replyAuthors,
                              PostWritePermission permission) {}

    /** 仅组装本次请求的页面。占位根保留位置，不读其互动或作者；真实回复仍需通过主体和根资格核验。 */
    private ThreadPage threadPage(long post, boolean qa, List<Comment> nodes) {
        var visible = nodes.stream()
                .filter(c -> c.getParentId() != null || (c.getDeletedAt() == null && c.getStatus() == 1))
                .toList();
        var ids = visible.stream().map(Comment::getId).distinct().toList();
        if (ids.isEmpty()) return new ThreadPage(qa, new PageLikes(Map.of(), Map.of()),
                Map.of(), Map.of(), PostWritePermission.denied("NOT_AUTHORIZED"));
        var reactions = counts.pageLikes(TargetType.COMMENT, ids);
        var targetIds = nodes.stream().filter(c -> c.getParentId() != null)
                .map(CommentThreads::replyTargetId).distinct().toList();
        var targets = new HashMap<Long, Comment>();
        if (!targetIds.isEmpty()) {
            comments.replyTargets(post, targetIds).forEach(row -> targets.put(row.getId(), row));
        }
        var permission = PostWritePermission.community(accounts.canWriteCommunityContent(UserContext.getUserId()));
        var authors = new HashSet<Long>();
        var replyAuthors = new HashMap<Long, Long>();
        for (var node : visible) {
            authors.add(node.getUserId());
            if (node.getParentId() == null) continue;
            var target = targets.get(replyTargetId(node));
            if (target != null && (Objects.equals(target.getId(), node.getParentId())
                    || Objects.equals(target.getParentId(), node.getParentId()))) {
                authors.add(target.getUserId());
                replyAuthors.put(node.getId(), target.getUserId());
            }
        }
        return new ThreadPage(qa, reactions, users.requireBriefs(authors), replyAuthors, permission);
    }

    private Root root(Comment c, List<Comment> replies, int count, ThreadPage page) {
        var preview = replies.stream().map(r -> reply(r, page)).toList();
        if (c.getDeletedAt() != null || c.getStatus() != 1)
            return new PlaceholderRoot(c.getId(), c.getStatus() == 3 ? "AUTHOR_DELETED" : "ADMIN_HIDDEN",
                    c.getCreatedAt(), count, preview, PostWritePermission.denied("NOT_AUTHORIZED"));
        return new VisibleRoot(c.getId(), Objects.toString(c.getContent(), ""), c.getImageUrl(),
                page.authors().get(c.getUserId()), c.getCreatedAt(),
                page.reactions().counts().getOrDefault(c.getId(), 0), page.reactions().liked().getOrDefault(c.getId(), false),
                count, preview, page.permission(), "VISIBLE", CommunityVisibility.kind(c, page.qa()),
                page.qa() ? mentorAnswers.getObject().attribution(c) : null);
    }

    private Reply reply(Comment c, ThreadPage page) {
        var replyAuthor = page.replyAuthors().get(c.getId());
        var replyTo = replyAuthor == null ? null : page.authors().get(replyAuthor);
        return new Reply(c.getId(), c.getParentId(), Objects.toString(c.getContent(), ""),
                page.authors().get(c.getUserId()), replyTo, c.getReplyToCommentId(), c.getCreatedAt(),
                page.reactions().counts().getOrDefault(c.getId(), 0), page.reactions().liked().getOrDefault(c.getId(), false),
                page.permission(), CommunityVisibility.kind(c, page.qa()));
    }

    private static Long replyTargetId(Comment reply) {
        return reply.getReplyToCommentId() == null ? reply.getParentId() : reply.getReplyToCommentId();
    }

    private boolean requireCommunity(long id) {
        String type = posts.require(id, false).postType();
        if (!PostType.isCommunityCode(type)) throw CommunityVisibility.missing();
        return PostType.MENTOR_QA.name().equals(type);
    }
}
