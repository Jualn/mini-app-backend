package cn.jualn.miniapp.module.interact.service;

import cn.jualn.miniapp.module.interact.service.access.InteractionAccess;
import cn.jualn.miniapp.module.interact.service.count.InteractionCounts;
import cn.jualn.miniapp.module.interact.service.like.InteractionLikeQueries;
import cn.jualn.miniapp.module.interact.service.like.InteractionLikes;
import cn.jualn.miniapp.module.interact.service.like.LikeCache;
import cn.jualn.miniapp.module.interact.service.like.LikeNotifications;
import cn.jualn.miniapp.module.interact.service.share.InteractionShares;
import cn.jualn.miniapp.module.interact.service.subject.InteractionSubjects;
import cn.jualn.miniapp.module.interact.service.view.InteractionViews;

import cn.jualn.miniapp.common.constant.RedisKeyConstant;
import cn.jualn.miniapp.common.context.UserContext;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.infrastructure.cache.RedisPendingDeltas;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.activity.service.query.ActivityPublicAccess;
import cn.jualn.miniapp.module.article.service.interaction.ArticleInteractions;
import cn.jualn.miniapp.module.comment.service.article.ArticleCommentNotifications;
import cn.jualn.miniapp.module.comment.api.CommentNotificationFactsService;
import cn.jualn.miniapp.module.comment.service.access.CommentTargetAccess;
import cn.jualn.miniapp.module.interact.entity.*;
import cn.jualn.miniapp.module.interact.mapper.*;
import cn.jualn.miniapp.module.notify.payload.NotifyPayload;
import cn.jualn.miniapp.module.notify.api.NotifyService;
import cn.jualn.miniapp.module.post.api.PostNotificationFactsService;
import cn.jualn.miniapp.module.post.service.access.PostPublicAccess;
import cn.jualn.miniapp.module.publicevent.service.query.PublicEventPublicAccess;
import cn.jualn.miniapp.module.user.model.UserBrief;
import cn.jualn.miniapp.module.user.service.account.UserAccountService;
import cn.jualn.miniapp.module.user.service.profile.PublicProfiles;
import java.sql.Connection;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import javax.sql.DataSource;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;
import org.springframework.context.annotation.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.datasource.ConnectionHolder;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.util.AopTestUtils;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Real Spring wiring, proxies and JDBC transaction manager; JDBC, persistence and effects are doubles. */
class InteractionCapabilitiesSpringTest {
    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement(proxyTargetClass = true)
    @Import({InteractionLikes.class, InteractionLikeQueries.class, InteractionCounts.class,
            InteractionShares.class, InteractionViews.class, InteractionAccess.class,
            LikeCache.class, LikeNotifications.class})
    static class Config {
        @Bean cn.jualn.miniapp.module.post.service.access.PostPublicAccess legacyPostAccess(){
            var access=mock(cn.jualn.miniapp.module.post.service.access.PostPublicAccess.class);
            when(access.require(anyLong(),anyBoolean())).thenReturn(new cn.jualn.miniapp.module.post.api.PostCommentAccess(100L,"LEGACY"));
            return access;
        }

        @Bean DataSource dataSource() throws Exception {
            var source = mock(DataSource.class);
            when(source.getConnection()).thenAnswer(invocation -> {
                var connection = mock(Connection.class);
                when(connection.getAutoCommit()).thenReturn(true);
                return connection;
            });
            return source;
        }
        @Bean DataSourceTransactionManager transactions(DataSource source) { return new DataSourceTransactionManager(source); }
        @Bean cn.jualn.miniapp.module.interact.mapper.PostInteractionMapper postFacts(){return mock(cn.jualn.miniapp.module.interact.mapper.PostInteractionMapper.class);}
        @Bean cn.jualn.miniapp.module.post.service.personal.SavedPosts community(){return mock(cn.jualn.miniapp.module.post.service.personal.SavedPosts.class);}
        @Bean LikeRecordMapper likes() { return mock(LikeRecordMapper.class); }
        @Bean ShareRecordMapper shares() { return mock(ShareRecordMapper.class); }
        @Bean ViewLogMapper views() { return mock(ViewLogMapper.class); }
        @Bean RedisPendingDeltas deltas() { return mock(RedisPendingDeltas.class); }
        @Bean RedisService cache() { return mock(RedisService.class); }
        @Bean InteractionSubjects subjects() { return mock(InteractionSubjects.class); }
        @Bean PostNotificationFactsService posts() { return mock(PostNotificationFactsService.class); }
        @Bean CommentNotificationFactsService comments() { return mock(CommentNotificationFactsService.class); }
        @Bean PublicProfiles users() { return mock(PublicProfiles.class); }
        @Bean UserAccountService accounts() { return mock(UserAccountService.class); }
        @Bean NotifyService notifications() { return mock(NotifyService.class); }
        @Bean ArticleInteractions articles() { return mock(ArticleInteractions.class); }
        @Bean ActivityPublicAccess activities() { return mock(ActivityPublicAccess.class); }
        @Bean PublicEventPublicAccess events() { return mock(PublicEventPublicAccess.class); }
        @Bean CommentTargetAccess access() { return mock(CommentTargetAccess.class); }
        @Bean ArticleCommentNotifications articleComments() { return mock(ArticleCommentNotifications.class); }
    }

    @BeforeAll static void mapperMetadata() {
        var assistant = new org.apache.ibatis.builder.MapperBuilderAssistant(
                new com.baomidou.mybatisplus.core.MybatisConfiguration(), "");
        com.baomidou.mybatisplus.core.metadata.TableInfoHelper.initTableInfo(assistant, LikeRecord.class);
    }
    @BeforeEach void identity() { UserContext.setUserId(7L); }
    @AfterEach void clearIdentity() { UserContext.clear(); }

    private void notificationFacts(AnnotationConfigApplicationContext context) {
        when(context.getBean(PostNotificationFactsService.class).published(42L))
                .thenReturn(new PostNotificationFactsService.Fact(42, 8, "post title", "post quote"));
        when(context.getBean(PublicProfiles.class).getSimpleInfo(7L))
                .thenReturn(UserBrief.builder().id(7L).nickname("actor").build());
    }

    @Test void newLikeFreezesNotificationInTheWriteTransactionAndInvalidatesLegacyCacheAfterCommit() {
        try (var context = new AnnotationConfigApplicationContext(Config.class)) {
            notificationFacts(context);
            var source = context.getBean(DataSource.class);
            var held = new AtomicReference<Object>();
            var mapper = context.getBean(LikeRecordMapper.class);
            var cache = context.getBean(RedisService.class);
            var notifications = context.getBean(NotifyService.class);
            when(mapper.insert(any(LikeRecord.class))).thenAnswer(invocation -> {
                assertTrue(TransactionSynchronizationManager.isActualTransactionActive());
                held.set(TransactionSynchronizationManager.getResource(source));
                return 1;
            });
            when(cache.delete(RedisKeyConstant.likeCount("post", 42L))).thenAnswer(invocation -> {
                verify(((ConnectionHolder) held.get()).getConnection()).commit();
                return true;
            });
            doAnswer(invocation -> {
                assertSame(held.get(), TransactionSynchronizationManager.getResource(source));
                verifyNoInteractions(cache);
                return null;
            }).when(notifications).processNotificationPayload(any());

            context.getBean(InteractionLikes.class).like(TargetType.POST, 42L);

            var payload = ArgumentCaptor.forClass(NotifyPayload.class);
            verify(notifications).processNotificationPayload(payload.capture());
            assertEquals("like:POST:42:actor:7:recipient:8", payload.getValue().getSourceKey());
            assertEquals("post quote", payload.getValue().getSnapshot().presentation().quote());
            verify(cache).delete(RedisKeyConstant.likeStatus(7L, "post", 42L));
            verify(cache).delete(RedisKeyConstant.likeCount("post", 42L));
            verifyNoMoreInteractions(cache);
            assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
        }
    }

    @Test void notificationFailureRollsBackTheTransactionAndDoesNotRunLikeCacheEffects() throws Exception {
        try (var context = new AnnotationConfigApplicationContext(Config.class)) {
            notificationFacts(context);
            var source = context.getBean(DataSource.class);
            var connection = new AtomicReference<Connection>();
            when(context.getBean(LikeRecordMapper.class).insert(any(LikeRecord.class))).thenAnswer(invocation -> {
                connection.set(((ConnectionHolder) TransactionSynchronizationManager.getResource(source)).getConnection());
                return 1;
            });
            doThrow(new IllegalStateException("synthetic notification failure"))
                    .when(context.getBean(NotifyService.class)).processNotificationPayload(any());

            assertThrows(IllegalStateException.class,
                    () -> context.getBean(InteractionLikes.class).like(TargetType.POST, 42L));

            verify(connection.get()).rollback();
            verify(connection.get(), never()).commit();
            verifyNoInteractions(context.getBean(RedisService.class));
        }
    }

    @Test void duplicateLikeInvalidatesStatusWithoutAnotherNotificationOrCounterChange() {
        try (var context = new AnnotationConfigApplicationContext(Config.class)) {
            when(context.getBean(LikeRecordMapper.class).insert(any(LikeRecord.class)))
                    .thenThrow(new DuplicateKeyException("synthetic duplicate"));
            context.getBean(InteractionLikes.class).like(TargetType.POST, 42L);
            var cache = context.getBean(RedisService.class);
            verify(cache).delete(RedisKeyConstant.likeStatus(7L, "post", 42L));
            verifyNoMoreInteractions(cache);
            verifyNoInteractions(context.getBean(NotifyService.class), context.getBean(PostNotificationFactsService.class));
        }
    }

    @Test void missingLikeDeletionInvalidatesStatusWithoutDecrementingCount() {
        try (var context = new AnnotationConfigApplicationContext(Config.class)) {
            context.getBean(InteractionLikes.class).unlike(TargetType.POST, 42L);
            var cache = context.getBean(RedisService.class);
            verify(cache).delete(RedisKeyConstant.likeStatus(7L, "post", 42L));
            verifyNoMoreInteractions(cache);
            verifyNoInteractions(context.getBean(NotifyService.class));
        }
    }

    @Test void shareOwnsItsRecordAndArticleStatisticsWithoutLikeOrNotificationEffects() {
        try (var context = new AnnotationConfigApplicationContext(Config.class)) {
            var mapper = context.getBean(ShareRecordMapper.class);
            when(mapper.insert(any(ShareRecord.class))).thenAnswer(invocation -> {
                assertTrue(TransactionSynchronizationManager.isActualTransactionActive());
                return 1;
            });
            context.getBean(InteractionShares.class).share(TargetType.ARTICLE, 42L, 1);
            var record = ArgumentCaptor.forClass(ShareRecord.class);
            verify(mapper).insert(record.capture());
            assertEquals(7L, record.getValue().getUserId());
            assertEquals(1, record.getValue().getPlatform());
            verify(context.getBean(ArticleInteractions.class)).rebuildStatistics(42L);
            verifyNoInteractions(context.getBean(LikeRecordMapper.class), context.getBean(NotifyService.class),
                    context.getBean(RedisService.class));
        }
    }

    @Test void articleViewsKeepDailyDeduplicationAndOrdinaryViewsKeepRedisDeltas() {
        try (var context = new AnnotationConfigApplicationContext(Config.class)) {
            var mapper = context.getBean(ViewLogMapper.class);
            when(mapper.insert(any(ViewLog.class))).thenReturn(1).thenThrow(new DuplicateKeyException("same day"));
            var views = context.getBean(InteractionViews.class);
            views.view(TargetType.ARTICLE, 42L);
            views.view(TargetType.ARTICLE, 42L);
            var records = ArgumentCaptor.forClass(ViewLog.class);
            verify(mapper, times(2)).insert(records.capture());
            assertTrue(records.getAllValues().stream().allMatch(row -> row.getUserId().equals(7L)
                    && row.getViewDay().equals(LocalDate.now(ZoneId.of("Asia/Shanghai")))));
            verify(context.getBean(ArticleInteractions.class)).rebuildStatistics(42L);
            var cache = context.getBean(RedisPendingDeltas.class);
            verifyNoInteractions(cache, context.getBean(RedisService.class));
            var delta = RedisKeyConstant.viewDelta("post", 43L);
            when(cache.addPendingDelta(delta, RedisKeyConstant.VIEW_DIRTY_SET, 1L, RedisKeyConstant.VIEW_DELTA_TTL))
                    .thenAnswer(invocation -> {
                        assertTrue(TransactionSynchronizationManager.isActualTransactionActive());
                        return true;
                    });
            views.view(TargetType.POST, 43L);
            verifyNoInteractions(context.getBean(RedisService.class));
            verify(cache).addPendingDelta(delta, RedisKeyConstant.VIEW_DIRTY_SET, 1L, RedisKeyConstant.VIEW_DELTA_TTL);
            verifyNoMoreInteractions(cache);
            verifyNoInteractions(context.getBean(NotifyService.class), context.getBean(LikeRecordMapper.class));
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.EnumSource(value = TargetType.class,
            names = {"POST", "ACTIVITY", "EXAM", "COMMENT", "ARTICLE"})
    void currentLikeFactsWinRegardlessOfHotOrColdKeysAndBatchesIncludeZeros(TargetType type) {
        try (var context = new AnnotationConfigApplicationContext(Config.class)) {
            var counts = context.getBean(InteractionCounts.class);
            var likes = context.getBean(InteractionLikeQueries.class);
            var mapper = context.getBean(LikeRecordMapper.class);
            var cache = context.getBean(RedisService.class);
            when(cache.getLong(RedisKeyConstant.likeCount(type.getKey(), 42L))).thenReturn(900L);
            when(cache.getString(RedisKeyConstant.likeStatus(7L, type.getKey(), 42L))).thenReturn(RedisService.NULL_VALUE);
            when(mapper.selectCount(any())).thenReturn(3L, 0L);
            when(mapper.exists(any())).thenReturn(true, false);
            var row = new LikeCountRow();
            row.setTargetId(42L);
            row.setCount(3);
            var ids = List.of(42L, 43L);
            if (type == TargetType.POST) {
                when(context.getBean(PostPublicAccess.class).interactionPage(ids))
                        .thenReturn(new PostPublicAccess.InteractionPage(Set.copyOf(ids), true));
            }
            when(mapper.selectLikeCountBatch(type.getCode(), ids)).thenReturn(List.of(row));
            when(mapper.selectLikedTargetIds(7L, type.getCode(), ids)).thenReturn(Set.of(42L));

            assertEquals(3L, counts.getLikeCount(type, 42L));
            assertEquals(0L, counts.getLikeCount(type, 43L));
            assertTrue(likes.isLiked(type, 42L));
            assertFalse(likes.isLiked(type, 43L));
            var page = List.of(42L, 43L, 42L);
            var reactions = counts.pageLikes(type, page);
            assertEquals(Map.of(42L, 3, 43L, 0), reactions.counts());
            assertEquals(Map.of(42L, true, 43L, false), reactions.liked());
            var empty = counts.pageLikes(type, List.of());
            assertTrue(empty.counts().isEmpty());
            assertTrue(empty.liked().isEmpty());
            if (type == TargetType.COMMENT) verify(context.getBean(CommentTargetAccess.class)).requirePublicPage(ids);
            else verifyNoInteractions(context.getBean(CommentTargetAccess.class));
            verify(mapper, times(2)).selectCount(any());
            verify(mapper, times(2)).exists(any());
            verify(mapper).selectLikeCountBatch(type.getCode(), ids);
            verify(mapper).selectLikedTargetIds(7L, type.getCode(), ids);
            verifyNoMoreInteractions(mapper);
            verifyNoInteractions(cache);
        }
    }

    @Test void oneWithdrawnSubjectAbortsTheWholeBatchBeforeReadingAnyLikes() {
        try (var context = new AnnotationConfigApplicationContext(Config.class)) {
            doThrow(ContractProblemException.notFound("hidden")).when(context.getBean(ActivityPublicAccess.class))
                    .require(43L, false);
            var page = List.of(42L, 43L);
            assertThrows(ContractProblemException.class, () -> context.getBean(InteractionCounts.class)
                    .pageLikes(TargetType.ACTIVITY, page));
            assertThrows(ContractProblemException.class, () -> context.getBean(InteractionCounts.class)
                    .contentPage(TargetType.ACTIVITY, page));
            verifyNoInteractions(context.getBean(LikeRecordMapper.class), context.getBean(RedisService.class));
        }
    }

    @Test void hiddenSubjectsCannotUseCountCachesOrPersistenceFallbacks() {
        try (var context = new AnnotationConfigApplicationContext(Config.class)) {
            doThrow(ContractProblemException.notFound("帖子不存在")).when(context.getBean(PostPublicAccess.class))
                    .require(42L, false);
            var counts = context.getBean(InteractionCounts.class);
            assertThrows(ContractProblemException.class, () -> counts.getLikeCount(TargetType.POST, 42L));
            assertThrows(ContractProblemException.class, () -> counts.getShareCount(TargetType.POST, 42L));
            assertThrows(ContractProblemException.class, () -> counts.getViewCount(TargetType.POST, 42L));
            verifyNoInteractions(context.getBean(RedisService.class), context.getBean(LikeRecordMapper.class),
                    context.getBean(ShareRecordMapper.class));
        }
    }

    @Test void directSubjectsUseOwnerReadOrWriteGuardsAndNeverCommentOrCounterDispatch() {
        try (var context = new AnnotationConfigApplicationContext(Config.class)) {
            var access = context.getBean(InteractionAccess.class);
            var posts = context.getBean(PostPublicAccess.class);
            var activities = context.getBean(ActivityPublicAccess.class);
            var events = context.getBean(PublicEventPublicAccess.class);
            var articles = context.getBean(ArticleInteractions.class);
            for (boolean mutation : List.of(false, true)) {
                access.guardPublic(TargetType.POST, 10L, mutation);
                access.guardPublic(TargetType.ACTIVITY, 11L, mutation);
                access.guardPublic(TargetType.EXAM, 12L, mutation);
                access.guardPublic(TargetType.ARTICLE, 13L, mutation);
                verify(posts).require(10L, mutation);
                verify(activities).require(11L, mutation);
                verify(events).require(12L, mutation);
            }
            verify(articles).assertPublic(13L);
            verify(articles).lockInteraction(13L, false);
            UserAccountService accounts = AopTestUtils.getUltimateTargetObject(context.getBean(UserAccountService.class));
            verify(accounts, times(2)).assertLoginAllowed(7L);
            verifyNoInteractions(context.getBean(CommentTargetAccess.class), context.getBean(InteractionSubjects.class));
        }
    }

    @Test void articleCommentCountRequiresTheCurrentActorEvenOnTheLegacyAnonymousRoute() {
        try (var context = new AnnotationConfigApplicationContext(Config.class)) {
            var comments = context.getBean(CommentTargetAccess.class);
            var counts = context.getBean(InteractionCounts.class);
            when(comments.articleId(10L)).thenReturn(99L);
            UserContext.clear();
            assertEquals(401, assertThrows(ContractProblemException.class,
                    () -> counts.getLikeCount(TargetType.COMMENT, 10L)).getStatus().value());
            UserContext.setUserId(8L);
            UserAccountService accounts = AopTestUtils.getUltimateTargetObject(context.getBean(UserAccountService.class));
            doThrow(ContractProblemException.forbidden("banned")).when(accounts).assertLoginAllowed(8L);
            assertEquals(403, assertThrows(ContractProblemException.class,
                    () -> counts.getLikeCount(TargetType.COMMENT, 10L)).getStatus().value());
            verify(comments, never()).requirePublic(anyLong(), anyBoolean());
            verifyNoInteractions(context.getBean(LikeRecordMapper.class));
        }
    }

    @Test void contentPageChecksAllDistinctIdsBeforeReadingAnyFactsAndDoesNotReuseEligibilityAcrossActors() {
        try (var context = new AnnotationConfigApplicationContext(Config.class)) {
            var ids = List.of(42L, 43L);
            var posts = context.getBean(PostPublicAccess.class);
            var mapper = context.getBean(LikeRecordMapper.class);
            var subject = mock(cn.jualn.miniapp.module.interact.api.InteractionSubject.class);
            when(context.getBean(InteractionSubjects.class).require(TargetType.POST)).thenReturn(subject);
            when(subject.viewCounts(ids)).thenReturn(Map.of(42L, 4, 43L, 2));
            when(posts.interactionPage(ids)).thenReturn(new PostPublicAccess.InteractionPage(Set.copyOf(ids), true),
                    new PostPublicAccess.InteractionPage(Set.of(42L), true));
            when(mapper.selectLikedTargetIds(7L, TargetType.POST.getCode(), ids)).thenReturn(Set.of(42L));
            var counts = context.getBean(InteractionCounts.class);
            var page = counts.contentPage(TargetType.POST, List.of(42L, 43L, 42L));
            assertEquals(Map.of(42L, true, 43L, false), page.likes().liked());
            assertEquals(Map.of(42L, 4, 43L, 2), page.views());
            UserContext.setUserId(8L);
            assertEquals(404, assertThrows(ContractProblemException.class,
                    () -> counts.contentPage(TargetType.POST, ids)).getStatus().value());
            verify(posts, times(2)).interactionPage(ids);
            verifyNoMoreInteractions(posts);
            verify(mapper).selectLikedTargetIds(7L, TargetType.POST.getCode(), ids);
            verify(mapper).selectLikeCountBatch(TargetType.POST.getCode(), ids);
            verifyNoMoreInteractions(mapper);
            verify(subject).viewCounts(ids);
            verifyNoInteractions(context.getBean(CommentTargetAccess.class), context.getBean(RedisService.class));
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"NORMAL", "MENTOR_QA"})
    void communityLikesDoNotCreateNotifications(String type) {
        try (var context = new AnnotationConfigApplicationContext(Config.class)) {
            notificationFacts(context);
            when(context.getBean(cn.jualn.miniapp.module.post.service.access.PostPublicAccess.class).require(42L, false))
                    .thenReturn(new cn.jualn.miniapp.module.post.api.PostCommentAccess(8L, type));
            when(context.getBean(LikeRecordMapper.class).insert(any(LikeRecord.class))).thenReturn(1);
            context.getBean(InteractionLikes.class).like(TargetType.POST, 42L);
            verify(context.getBean(LikeRecordMapper.class)).insert(any(LikeRecord.class));
            verifyNoInteractions(context.getBean(NotifyService.class));
        }
    }
}
