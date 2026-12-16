package cn.jualn.miniapp.module.interact.service;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.constant.RedisKeyConstant;
import cn.jualn.miniapp.common.constant.UserContext;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.interact.entity.LikeRecord;
import cn.jualn.miniapp.module.interact.mapper.LikeRecordMapper;
import cn.jualn.miniapp.module.interact.mapper.ShareRecordMapper;
import cn.jualn.miniapp.module.interact.mapper.ViewLogMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.InjectMocks;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InteractionEffectsTest {

    @Mock
    private LikeRecordMapper likeRecordMapper;
    @Mock
    private ShareRecordMapper shareRecordMapper;
    @Mock
    private ViewLogMapper viewLogMapper;
    @Mock
    private RedisService redisService;
    @Mock private cn.jualn.miniapp.module.interact.service.subject.InteractionSubjects subjects;
    @Mock private cn.jualn.miniapp.module.interact.api.InteractionSubject examSubject;
    @Mock private cn.jualn.miniapp.module.post.api.PostNotificationFactsService postNotificationFacts;
    @Mock private cn.jualn.miniapp.module.comment.api.CommentNotificationFactsService commentNotificationFacts;
    @Mock private cn.jualn.miniapp.module.user.service.profile.PublicProfiles userService;
    @Mock private cn.jualn.miniapp.module.user.service.account.UserAccountService userAccounts;
    @Mock private cn.jualn.miniapp.module.notify.api.NotifyService notifyService;
    @Mock private cn.jualn.miniapp.module.article.service.interaction.ArticleInteractions articleService;
    @Mock private cn.jualn.miniapp.module.comment.service.access.CommentTargetAccess commentTargetAccess;
    @Mock private cn.jualn.miniapp.module.comment.service.article.ArticleCommentNotifications articleCommentNotifications;
    @InjectMocks private InteractionTestServices service;

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test
    void like_shouldInsertAndInvalidateLegacyEntriesEvenWhenCold() {
        UserContext.setUserId(8L);
        when(likeRecordMapper.insert(any(LikeRecord.class))).thenReturn(1);

        service.likes().like(TargetType.POST, 100L);

        verify(likeRecordMapper).insert(any(LikeRecord.class));
        verify(redisService).delete(RedisKeyConstant.likeStatus(8L, "post", 100L));
        verify(redisService).delete(RedisKeyConstant.likeCount("post", 100L));
        org.mockito.Mockito.verifyNoMoreInteractions(redisService);
    }

    @Test
    void unlike_shouldDeleteAndInvalidateLegacyEntriesEvenWhenCold() {
        UserContext.setUserId(8L);
        when(likeRecordMapper.delete(any())).thenReturn(1);

        service.likes().unlike(TargetType.POST, 100L);

        verify(likeRecordMapper).delete(any());
        verify(redisService).delete(RedisKeyConstant.likeStatus(8L, "post", 100L));
        verify(redisService).delete(RedisKeyConstant.likeCount("post", 100L));
        org.mockito.Mockito.verifyNoMoreInteractions(redisService);
    }

    @Test
    void getViewCount_shouldCombinePersistedCountAndPendingDelta() {
        when(redisService.getLong(RedisKeyConstant.viewDelta(TargetType.EXAM.getKey(), 200L))).thenReturn(2L);
        when(subjects.require(TargetType.EXAM)).thenReturn(examSubject);
        when(examSubject.viewCount(200L)).thenReturn(3L);

        long count = service.counts().getViewCount(TargetType.EXAM, 200L);

        assertEquals(5L, count);
        verify(service.events()).require(200L, false);
        org.mockito.Mockito.verifyNoInteractions(commentTargetAccess);
    }

    @Test
    void getShareCount_shouldReturnDbCount() {
        when(shareRecordMapper.selectCount(any())).thenReturn(2L);

        long count = service.counts().getShareCount(TargetType.POST, 200L);

        assertEquals(2L, count);
    }

    @Test
    void hiddenSubjectCannotReceiveLikesOrCacheEffects() {
        UserContext.setUserId(8L);
        org.mockito.Mockito.doThrow(ContractProblemException.forbidden("Subject is hidden"))
                .when(service.posts()).require(100L, true);
        org.junit.jupiter.api.Assertions.assertThrows(ContractProblemException.class,
                () -> service.likes().like(TargetType.POST, 100L));
        org.mockito.Mockito.verifyNoInteractions(commentTargetAccess, likeRecordMapper, redisService);
    }

    @Test
    void bannedUserCannotReachSubjectOrWriteInteraction() {
        UserContext.setUserId(8L);
        org.mockito.Mockito.doThrow(ContractProblemException.forbidden("Account is banned")).when(userAccounts).assertLoginAllowed(8L);
        org.junit.jupiter.api.Assertions.assertThrows(ContractProblemException.class,
                () -> service.likes().like(TargetType.POST, 100L));
        org.mockito.Mockito.verifyNoInteractions(service.posts(), commentTargetAccess, likeRecordMapper, redisService);
    }
}
