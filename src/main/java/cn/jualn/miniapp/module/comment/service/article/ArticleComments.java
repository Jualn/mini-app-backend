package cn.jualn.miniapp.module.comment.service.article;

import cn.jualn.miniapp.common.pagination.QueryBoundCursor;
import cn.jualn.miniapp.module.article.api.ArticleSafetyChecks;
import cn.jualn.miniapp.module.article.service.interaction.ArticleInteractions;

import cn.jualn.miniapp.common.web.StrictJsonFields;

import cn.jualn.miniapp.module.article.service.read.ArticleQueries;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.comment.entity.Comment;
import cn.jualn.miniapp.module.comment.mapper.CommentMapper;
import cn.jualn.miniapp.module.comment.service.access.CommentTargetAccess;
import cn.jualn.miniapp.module.interact.service.count.InteractionCounts;
import cn.jualn.miniapp.module.interact.service.like.InteractionLikeQueries;
import cn.jualn.miniapp.module.user.service.account.UserAccountService;
import cn.jualn.miniapp.module.user.service.profile.PublicProfiles;
import java.time.LocalDateTime;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ArticleComments {
    private final CommentMapper comments;
    private final ArticleInteractions articles;
    private final ArticleQueries articleQueries;
    private final ArticleSafetyChecks safety;
    private final ArticleCommentWriter writer;
    private final PublicProfiles users;
    private final UserAccountService userAccounts;
    private final InteractionCounts interactionCounts;
    private final InteractionLikeQueries interactionLikeQueries;
    private final CommentTargetAccess targets;

    public ArticleCommentDetail create(long articleId, CreateArticleCommentCommand command) {
        long userId = ArticleCommentWriter.login();
        userAccounts.assertContentCreationAllowed(userId);
        articles.assertPublic(articleId);
        if (command == null || command.content() == null || StrictJsonFields.blank(command.content()) || StrictJsonFields.length(command.content()) > 1000
                || (command.replyToCommentId() != null && command.parentId() == null))
            StrictJsonFields.invalid("#/content", "Invalid comment");
        if (!articleQueries.getPublic(articleId).commentsEnabled())
            throw ContractProblemException.conflict("comments-disabled", "Comments are disabled");
        try {
            safety.text(userId, command.content());
        } catch (ContractProblemException e) {
            if ("/problems/content-rejected".equals(e.getType()))
                StrictJsonFields.invalid("#/content", "Comment was rejected by safety checks");
            throw e;
        }
        return result(writer.create(articleId, command, userId));
    }

    @Transactional(readOnly = true)
    public ArticleCommentPage list(long articleId, Long parentId, String cursor, int size) {
        long userId = ArticleCommentWriter.login();
        articles.assertPublic(articleId);
        if (size < 1 || size > 50) StrictJsonFields.invalidQuery("#/pageSize", "pageSize must be 1..50");
        if (parentId != null) {
            targets.requireArticle(parentId, false);
            var root = comments.articleCommentIncludingDeleted(parentId);
            if (root.getParentId() != null || !Long.valueOf(articleId).equals(root.getTargetId()))
                throw CommentTargetAccess.unavailable();
        }
        String context = "comments/" + userId + "/" + articleId + "/" + parentId;
        String position = QueryBoundCursor.decode(cursor, context);
        LocalDateTime time = null;
        Long afterId = null;
        if (position != null) try {
            String[] parts = position.split("\\|", -1);
            if (parts.length != 2) throw new IllegalArgumentException();
            time = LocalDateTime.parse(parts[0]);
            afterId = Long.parseLong(parts[1]);
            if (afterId <= 0) throw new IllegalArgumentException();
        } catch (IllegalArgumentException e) {
            throw QueryBoundCursor.invalid();
        }
        var rows = comments.articlePage(articleId, parentId, time, afterId, size + 1);
        boolean more = rows.size() > size;
        var page = more ? rows.subList(0, size) : rows;
        String next = null;
        if (more) {
            var last = page.get(page.size() - 1);
            next = QueryBoundCursor.encode(last.getCreatedAt() + "|" + last.getId(), context);
        }
        if (page.isEmpty()) return new ArticleCommentPage(List.of(), next);
        var ids = page.stream().map(Comment::getId).toList();
        var counts = interactionCounts.batchGetLikeCount(TargetType.COMMENT, ids);
        var liked = interactionLikeQueries.batchIsLiked(TargetType.COMMENT, ids);
        return new ArticleCommentPage(page.stream()
                .map(row -> result(row, counts.get(row.getId()), liked.get(row.getId())))
                .toList(), next);
    }

    public void delete(long articleId, long commentId) {
        writer.delete(articleId, commentId);
    }

    private ArticleCommentDetail result(Comment c) {
        return result(c, interactionCounts.getLikeCount(TargetType.COMMENT, c.getId()),
                interactionLikeQueries.isLiked(TargetType.COMMENT, c.getId()));
    }

    private ArticleCommentDetail result(Comment c, long likeCount, boolean liked) {
        var author = users.getSimpleInfo(c.getUserId());
        if (author == null) throw new IllegalStateException("Effective comment author projection is missing");
        return new ArticleCommentDetail(c.getId(), c.getTargetId(), c.getContent(), author, c.getCreatedAt(), c.getParentId(), c.getReplyToCommentId(),
                likeCount, liked, c.getParentId() == null ? comments.articleReplyCount(c.getId()) : 0);
    }
}
