package cn.jualn.miniapp.module.subject;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.article.service.read.ArticleVisibility;
import cn.jualn.miniapp.module.comment.service.access.CommentSubjectVisibility;
import cn.jualn.miniapp.module.subject.mapper.SubjectExistenceMapper;
import cn.jualn.miniapp.module.subject.service.SubjectExistenceService;
import org.junit.jupiter.api.Test;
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
}
