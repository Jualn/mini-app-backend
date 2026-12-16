package cn.jualn.miniapp.module.post.service.access;

import cn.jualn.miniapp.common.constant.UserContext;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.post.entity.Post;
import cn.jualn.miniapp.module.post.mapper.PostMapper;
import cn.jualn.miniapp.module.post.service.growth.GrowthRecord;
import cn.jualn.miniapp.module.post.service.growth.GrowthRecordAccess;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PostInteractionPageTest {
    private final PostMapper mapper = mock(PostMapper.class);
    private final GrowthRecordAccess growth = mock(GrowthRecordAccess.class);
    private final PostPublicAccess posts = new PostPublicAccess(mapper);

    @BeforeAll static void metadata() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), Post.class);
    }

    PostInteractionPageTest() {
        @SuppressWarnings("unchecked")
        ObjectProvider<GrowthRecordAccess> provider = mock(ObjectProvider.class);
        when(provider.getObject()).thenReturn(growth);
        ReflectionTestUtils.setField(posts, "growth", provider);
    }

    @AfterEach void clear() {
        UserContext.clear();
    }

    @Test void currentOrdinaryFactsDriveVisibilityAndTypeWithOneReadForTheWholePage() {
        var ordinary = row(10L, "NORMAL");
        var question = row(11L, "MENTOR_QA");
        var expired = row(12L, "NORMAL");
        expired.setAuditStatus(0);
        expired.setCommunityVersion(true);
        expired.setTemporaryVisibleUntil(LocalDateTime.now(TimeConfig.BUSINESS_ZONE).minusMinutes(1));
        var hidden = row(13L, "MENTOR_QA");
        hidden.setAdminHidden(true);
        when(mapper.selectList(any())).thenReturn(List.of(ordinary, question, expired, hidden));
        var ids = List.of(10L, 11L, 12L, 13L);
        var page = posts.interactionPage(ids);
        assertTrue(page.allCommunity());
        assertEquals(Set.of(10L, 11L), page.visibleIds());
        assertEquals(404, assertThrows(ContractProblemException.class, () -> page.requireAll(ids)).getStatus().value());
        verify(mapper).selectList(any());
        verifyNoMoreInteractions(mapper);
        verifyNoInteractions(growth);
    }

    @Test void aGrowthBackedNormalPostRequiresCurrentMembershipForThePageAndUnlike() {
        Post underlying = row(22L, "NORMAL");
        when(mapper.selectList(any())).thenReturn(List.of(row(10L, "NORMAL")));
        when(mapper.selectById(22L)).thenReturn(underlying);
        when(growth.link(22L)).thenReturn(new GrowthRecord.Link(22L, "person", "branch", "GROWTH"));
        when(growth.readable(underlying, 7L, true)).thenReturn(true);
        when(growth.readable(underlying, 8L, true)).thenReturn(false);
        var ids = List.of(10L, 22L);
        UserContext.setUserId(7L);
        posts.interactionPage(ids).requireAll(ids);
        assertTrue(posts.isCommunityInteraction(22L));
        UserContext.setUserId(8L);
        var page = posts.interactionPage(ids);
        assertEquals(Set.of(10L), page.visibleIds());
        assertEquals(404, assertThrows(ContractProblemException.class, () -> page.requireAll(ids)).getStatus().value());
        assertEquals(404, assertThrows(ContractProblemException.class, () -> posts.isCommunityInteraction(22L))
                .getStatus().value());
        verify(growth, times(2)).readable(underlying, 7L, true);
        verify(growth, times(2)).readable(underlying, 8L, true);
        verify(mapper, never()).includingDeleted(22L);
    }

    @Test void growthSourceFailureIsNotTreatedAsAnOrdinaryOrSimplyHiddenPost() {
        var unavailable = new IllegalStateException("synthetic growth source failure");
        when(growth.link(22L)).thenThrow(unavailable);
        assertSame(unavailable, assertThrows(IllegalStateException.class, () -> posts.interactionPage(List.of(22L))));
        verify(mapper, never()).selectById(22L);
    }

    @Test void removedOrdinaryQuestionsRetainTheUnlikeClassificationButAreNotPublic() {
        Post question = row(11L, "MENTOR_QA");
        question.setDeletedAt(LocalDateTime.now(TimeConfig.BUSINESS_ZONE));
        when(mapper.includingDeleted(11L)).thenReturn(question);
        assertTrue(posts.isCommunityInteraction(11L));
        assertEquals(404, assertThrows(ContractProblemException.class, () -> posts.require(11L, false)).getStatus().value());
    }

    private static Post row(long id, String type) {
        return Post.builder().id(id).postType(type).status(2).auditStatus(1).adminHidden(false).build();
    }
}
