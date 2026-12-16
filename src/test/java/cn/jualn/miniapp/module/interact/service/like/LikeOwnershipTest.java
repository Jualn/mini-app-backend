package cn.jualn.miniapp.module.interact.service.like;

import cn.jualn.miniapp.module.interact.service.InteractionTestServices;
import cn.jualn.miniapp.common.constant.UserContext;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.interact.entity.LikeRecord;
import cn.jualn.miniapp.module.interact.mapper.LikeRecordMapper;
import cn.jualn.miniapp.module.interact.mapper.ShareRecordMapper;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.post.mapper.PostMapper;
import cn.jualn.miniapp.module.post.service.access.PostPublicAccess;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.module.activity.mapper.ActivityMapper;
import cn.jualn.miniapp.module.publicevent.mapper.PublicEventMapper;
import cn.jualn.miniapp.module.post.api.PostNotificationFactsService;
import cn.jualn.miniapp.module.comment.api.CommentNotificationFactsService;
import cn.jualn.miniapp.module.user.service.profile.PublicProfiles;
import cn.jualn.miniapp.module.notify.api.NotifyService;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Set;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import static org.junit.jupiter.api.Assertions.*;

class LikeOwnershipTest {
    private final LikeRecordMapper mapper = mock(LikeRecordMapper.class);
    private final InteractionTestServices service = new InteractionTestServices(mapper, mock(ShareRecordMapper.class), mock(RedisService.class), new cn.jualn.miniapp.module.interact.service.subject.InteractionSubjects(java.util.List.of(new cn.jualn.miniapp.module.post.service.interaction.PostInteractionSubject(mock(PostMapper.class),mock(RedisService.class)),new cn.jualn.miniapp.module.activity.service.interaction.ActivityInteractionSubject(mock(ActivityMapper.class),mock(RedisService.class)),new cn.jualn.miniapp.module.publicevent.service.interaction.PublicEventInteractionSubject(mock(PublicEventMapper.class)))), mock(PostNotificationFactsService.class), mock(CommentNotificationFactsService.class), mock(PublicProfiles.class), org.mockito.Mockito.mock(cn.jualn.miniapp.module.user.service.account.UserAccountService.class), mock(NotifyService.class), org.mockito.Mockito.mock(cn.jualn.miniapp.module.article.service.interaction.ArticleInteractions.class), org.mockito.Mockito.mock(cn.jualn.miniapp.module.comment.service.access.CommentTargetAccess.class), org.mockito.Mockito.mock(cn.jualn.miniapp.module.interact.mapper.ViewLogMapper.class), org.mockito.Mockito.mock(cn.jualn.miniapp.module.comment.service.article.ArticleCommentNotifications.class));
    @AfterEach void close() { UserContext.clear(); }
    @Test void articleCountCannotUseTheLegacyAnonymousReadAllowance() {
        UserContext.clear();
        var denied=assertThrows(ContractProblemException.class,()->service.counts().getLikeCount(cn.jualn.miniapp.common.enums.TargetType.ARTICLE,42L));
        assertEquals(org.springframework.http.HttpStatus.UNAUTHORIZED,denied.getStatus());
        verifyNoInteractions(mapper);
    }
    @Test void unauthenticatedAndOtherOwnerAreDeniedBeforeReadingLikes() {
        assertThrows(ContractProblemException.class, () -> service.likeQueries().pageUserLikes(new UserLikeQuery()));
        UserContext.setUserId(7L);
        assertThrows(ContractProblemException.class, () -> service.likeQueries().pageUserLikes(UserLikeQuery.builder().userId(8L).build()));
        verifyNoInteractions(mapper);
    }
    @Test void absentOwnerIsBoundToActorAndLikeCursorIsPreserved() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), LikeRecord.class);
        UserContext.setUserId(7L);
        when(mapper.selectList(any())).thenReturn(List.of(LikeRecord.builder().id(19L).targetId(42L).targetType(1).userId(7L).build()));
        when(service.posts().interactionPage(List.of(42L))).thenReturn(new PostPublicAccess.InteractionPage(Set.of(42L), true));
        var query = new UserLikeQuery(); var results = service.likeQueries().pageUserLikes(query);
        assertEquals(7L, query.getUserId()); assertEquals(19L, results.get(0).getId()); assertEquals(42L, results.get(0).getTargetId());
    }

    @Test void postHistoryFillsPastHiddenRecordsWithoutAuthorizingRowsAfterTheCursor() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), LikeRecord.class);
        UserContext.setUserId(7L);
        when(mapper.selectList(any())).thenReturn(List.of(like(19L, 42L), like(18L, 43L)),
                List.of(like(15L, 49L), like(14L, 50L)));
        when(service.posts().interactionPage(List.of(42L, 43L)))
                .thenReturn(new PostPublicAccess.InteractionPage(Set.of(43L), true));
        when(service.posts().interactionPage(List.of(49L)))
                .thenReturn(new PostPublicAccess.InteractionPage(Set.of(49L), true));
        var rows = service.likeQueries().pageUserLikes(UserLikeQuery.builder()
                .targetType(TargetType.POST).pageSize(2).build());
        assertEquals(List.of(18L, 15L), rows.stream().map(LikeHistoryEntry::getId).toList());
        assertEquals(List.of(43L, 49L), rows.stream().map(LikeHistoryEntry::getTargetId).toList());
        verify(service.posts(), times(2)).interactionPage(any());
        verify(mapper, times(2)).selectList(any());
        verifyNoMoreInteractions(mapper);
    }

    private static LikeRecord like(long id, long target) {
        return LikeRecord.builder().id(id).targetId(target).targetType(TargetType.POST.getCode()).userId(7L).build();
    }
}
