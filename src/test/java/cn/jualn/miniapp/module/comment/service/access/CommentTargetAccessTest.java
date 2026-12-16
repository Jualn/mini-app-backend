package cn.jualn.miniapp.module.comment.service.access;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.activity.service.query.ActivityPublicAccess;
import cn.jualn.miniapp.module.article.service.interaction.ArticleInteractions;
import cn.jualn.miniapp.module.comment.entity.Comment;
import cn.jualn.miniapp.module.comment.mapper.CommentMapper;
import cn.jualn.miniapp.module.comment.mapper.CommunityCommentMapper;
import cn.jualn.miniapp.module.post.api.PostCommentAccess;
import cn.jualn.miniapp.module.post.service.access.PostPublicAccess;
import cn.jualn.miniapp.module.publicevent.service.query.PublicEventPublicAccess;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CommentTargetAccessTest {
    private final CommentMapper rows = mock(CommentMapper.class);
    private final CommunityCommentMapper community = mock(CommunityCommentMapper.class);
    private final PostPublicAccess posts = mock(PostPublicAccess.class);
    private final ActivityPublicAccess activities = mock(ActivityPublicAccess.class);
    private final ArticleInteractions articles = mock(ArticleInteractions.class);
    private final PublicEventPublicAccess events = mock(PublicEventPublicAccess.class);
    private final CommentTargetAccess access = new CommentTargetAccess(rows, articles, posts, activities, events, community);

    @Test void rootsAndPreviewsCheckEachRealOwnerOnceWithoutMixingEqualIds() {
        var ids = List.of(1L, 2L, 3L, 4L);
        when(rows.selectInteractionTargets(ids)).thenReturn(List.of(
                node(1, TargetType.ACTIVITY, 7, null), node(2, TargetType.ACTIVITY, 7, 1L),
                node(3, TargetType.EXAM, 7, null), node(4, TargetType.ARTICLE, 7, null)));

        access.requirePublicPage(ids);

        verify(activities).require(7L, false);
        verify(events).require(7L, false);
        verify(articles).assertPublic(7L);
        verify(rows).selectInteractionTargets(ids);
        verifyNoMoreInteractions(rows, activities, events, articles);
        verifyNoInteractions(posts, community);
    }

    @ParameterizedTest
    @ValueSource(strings = {"NORMAL", "MENTOR_QA"})
    void aRemovedRootCanAnchorOnlyExplicitCommunityRepliesAndCannotItselfBeLiked(String postType) {
        var ids = List.of(2L, 3L);
        Comment root = node(1, TargetType.POST, 7, null);
        root.setStatus(3);
        root.setDeletedAt(java.time.LocalDateTime.of(2026, 12, 1, 0, 0));
        Comment first = node(2, TargetType.POST, 7, 1L);
        Comment second = node(3, TargetType.POST, 7, 1L);
        when(rows.selectInteractionTargets(ids)).thenReturn(List.of(first, second));
        when(rows.selectInteractionTargets(List.of(1L))).thenReturn(List.of(root));
        when(posts.require(7L, false)).thenReturn(new PostCommentAccess(8L, postType));

        access.requirePublicPage(ids);
        verify(rows).selectInteractionTargets(ids);
        verify(rows).selectInteractionTargets(List.of(1L));
        verify(posts).require(7L, false);
        verifyNoMoreInteractions(rows, posts);

        second.setCommunityThread(false);
        assertMissing(() -> access.requirePublicPage(ids));
        assertMissing(() -> access.requirePublicPage(List.of(1L)));
    }

    @Test void aMissingOrMismatchedRootRejectsEvenAnOtherwisePublicArticleReply() {
        Comment reply = node(2, TargetType.ARTICLE, 7, 1L);
        Comment wrongArticle = node(1, TargetType.ARTICLE, 8, null);
        when(rows.selectInteractionTargets(List.of(2L))).thenReturn(List.of(reply));
        when(rows.selectInteractionTargets(List.of(1L))).thenReturn(
                List.of(), List.of(wrongArticle), List.of(node(1, TargetType.POST, 7, null)),
                List.of(node(1, TargetType.ARTICLE, 7, 4L)));
        for (int i = 0; i < 4; i++) assertMissing(() -> access.requirePublicPage(List.of(2L)));
        when(rows.articleCommentIncludingDeleted(2L)).thenReturn(reply);
        when(rows.articleCommentIncludingDeleted(1L)).thenReturn(wrongArticle);
        assertMissing(() -> access.requireArticle(2L, false));
        when(rows.lockArticleComment(1L)).thenReturn(wrongArticle);
        assertMissing(() -> access.requireArticle(2L, true));
        verify(rows, never()).lockArticleComment(2L);
    }

    @Test void aWriteLocksSubjectThenRootThenReplyAndRejectsChangedParentEvidence() {
        Comment reply = node(2, TargetType.ACTIVITY, 7, 1L);
        when(rows.selectInteractionTarget(2L)).thenReturn(reply);
        when(rows.lockReplyTarget(1L)).thenReturn(node(1, TargetType.ACTIVITY, 7, null));
        when(rows.lockReplyTarget(2L)).thenReturn(node(2, TargetType.ACTIVITY, 7, 8L));
        assertMissing(() -> access.requirePublic(2L, true));
        var order = inOrder(rows, activities);
        order.verify(rows).selectInteractionTarget(2L);
        order.verify(activities).require(7L, true);
        order.verify(rows).lockReplyTarget(1L);
        order.verify(rows).lockReplyTarget(2L);
        verifyNoInteractions(community, posts, articles, events);
    }

    @Test void unlikeClassificationUsesThePersistedPostAndPropagatesGrowthDenial() {
        when(community.get(31L)).thenReturn(node(31, TargetType.POST, 91, 30L));
        when(posts.isCommunityInteraction(91L)).thenThrow(ContractProblemException.notFound("hidden"));
        assertMissing(() -> access.isCommunityInteraction(31L));
        verify(community).get(31L);
        verify(posts).isCommunityInteraction(91L);
    }

    private static Comment node(long id, TargetType type, long target, Long parent) {
        return Comment.builder().id(id).targetType(type.getCode()).targetId(target)
                .parentId(parent).communityThread(true).status(1).build();
    }

    private static void assertMissing(org.junit.jupiter.api.function.Executable action) {
        assertEquals(404, assertThrows(ContractProblemException.class, action).getStatus().value());
    }
}
