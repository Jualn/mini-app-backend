package cn.jualn.miniapp.module.subject;

import cn.jualn.miniapp.common.constant.RedisKeyConstant;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.article.service.read.ArticleVisibility;
import cn.jualn.miniapp.module.comment.service.access.CommentSubjectVisibility;
import cn.jualn.miniapp.module.subject.mapper.SubjectExistenceMapper;
import cn.jualn.miniapp.module.subject.service.SubjectExistenceService;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SubjectExistenceServiceTest {
    @Test void articleCommentVisibilityCannotBeOverriddenByPositiveExistenceCache() {
        var redis=mock(RedisService.class);
        var projection=mock(SubjectExistenceMapper.class);
        var comments=mock(CommentSubjectVisibility.class);
        var articles=mock(ArticleVisibility.class);
        var service=new SubjectExistenceService(redis,projection,comments,articles);
        when(comments.articleVisibility(9L)).thenReturn(false,true,false);
        assertFalse(service.exists(TargetType.COMMENT,9L));
        assertTrue(service.exists(TargetType.COMMENT,9L));
        assertFalse(service.exists(TargetType.COMMENT,9L));
        verifyNoInteractions(redis,projection);
    }

    @Test void nonArticleCommentsKeepTheExistenceCacheButDoNotGainArticleAccess() {
        var redis = mock(RedisService.class);
        var projection = mock(SubjectExistenceMapper.class);
        var comments = mock(CommentSubjectVisibility.class);
        var service = new SubjectExistenceService(redis, projection, comments, mock(ArticleVisibility.class));
        when(comments.articleVisibility(9L)).thenReturn(null);
        when(redis.getString(cn.jualn.miniapp.common.constant.RedisKeyConstant.targetExists("comment", 9L)))
                .thenReturn("1");
        assertTrue(service.exists(TargetType.COMMENT, 9L));
        assertEquals("/problems/not-found", assertThrows(
                cn.jualn.miniapp.common.exception.ContractProblemException.class,
                () -> service.assertArticleComment(9L)).getType());
        verify(comments).articleCommentVisible(9L);
        verifyNoInteractions(projection);
    }

    @Test void unsupportedTypesAreRejectedBeforeAnySingleOrBatchCacheLookup() {
        var redis = mock(RedisService.class);
        var projection = mock(SubjectExistenceMapper.class);
        var comments = mock(CommentSubjectVisibility.class);
        var articles = mock(ArticleVisibility.class);
        var service = new SubjectExistenceService(redis, projection, comments, articles);
        for (var type : List.of(TargetType.USER, TargetType.OFFICIAL_CONTENT)) {
            var single = assertThrows(ContractProblemException.class, () -> service.assertExists(type, 7L));
            assertEquals(400, single.getStatus().value());
            assertEquals("/problems/validation-error", single.getType());
            var batch = assertThrows(ContractProblemException.class,
                    () -> service.assertAllExist(type, List.of(7L, 8L)));
            assertEquals(single.getStatus(), batch.getStatus());
            assertEquals(single.getType(), batch.getType());
            assertDoesNotThrow(() -> service.assertAllExist(type, List.of()));
        }
        verifyNoInteractions(redis, projection, comments, articles);
    }

    @Test void aCachedNegativeShortCircuitsUnknownIdsWithoutQueryingTheDatabase() {
        var redis = mock(RedisService.class);
        var projection = mock(SubjectExistenceMapper.class);
        var service = new SubjectExistenceService(redis, projection,
                mock(CommentSubjectVisibility.class), mock(ArticleVisibility.class));
        var found = RedisKeyConstant.targetExists("post", 1L);
        var missing = RedisKeyConstant.targetExists("post", 2L);
        var unknown = RedisKeyConstant.targetExists("post", 3L);
        when(redis.multiGet(List.of(found, missing, unknown), String.class))
                .thenReturn(Map.of(found, "1", missing, RedisService.NULL_VALUE));
        when(redis.isNullPlaceholder(RedisService.NULL_VALUE)).thenReturn(true);

        var error = assertThrows(ContractProblemException.class,
                () -> service.assertAllExist(TargetType.POST, List.of(1L, 2L, 3L)));
        assertEquals("/problems/not-found", error.getType());
        assertEquals("帖子不存在，id=[2]", error.getDiagnostic());
        verifyNoInteractions(projection);
    }

    @Test void batchMissesKeepThePerResultTtlsAndOriginalIdOrder() {
        var redis = mock(RedisService.class);
        var projection = mock(SubjectExistenceMapper.class);
        var service = new SubjectExistenceService(redis, projection,
                mock(CommentSubjectVisibility.class), mock(ArticleVisibility.class));
        var ids = List.of(3L, 1L, 2L, 3L);
        when(projection.existingIds(TargetType.ACTIVITY.getCode(), ids)).thenReturn(Set.of(1L));
        var error = assertThrows(ContractProblemException.class,
                () -> service.assertAllExist(TargetType.ACTIVITY, ids));
        assertEquals("活动不存在，id=[3, 2, 3]", error.getDiagnostic());
        verify(redis).set(RedisKeyConstant.targetExists("activity", 1L), "1", Duration.ofMinutes(10));
        verify(redis).setNullPlaceholder(RedisKeyConstant.targetExists("activity", 2L), Duration.ofSeconds(30));
        verify(redis, times(2)).setNullPlaceholder(
                RedisKeyConstant.targetExists("activity", 3L), Duration.ofSeconds(30));
    }
}
