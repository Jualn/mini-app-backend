package cn.jualn.miniapp.module.comment.service.governance;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.comment.mapper.CommunityCommentMapper;
import cn.jualn.miniapp.module.comment.mapper.CommunityCommentMapper.RestoreFact;
import cn.jualn.miniapp.module.comment.service.access.CommentTargetAccess;
import cn.jualn.miniapp.module.comment.service.mentor.MentorAnswers;
import cn.jualn.miniapp.module.post.service.growth.GrowthRecordAccess;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CommentRestoreBatchTest {
    @Test
    void readsPageFactsOnceAndPreservesHistoryAndEvidenceRequirements() {
        var community = mock(CommunityCommentMapper.class);
        var targets = mock(CommentTargetAccess.class);
        var service = new CommentGovernanceService(null, null, null, null, targets, community, null, null, null);
        var growth = mock(GrowthRecordAccess.class);
        ReflectionTestUtils.setField(service, "growth", growth);
        var mentor = mock(MentorAnswers.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<MentorAnswers> provider = mock(ObjectProvider.class);
        when(provider.getObject()).thenReturn(mentor);
        ReflectionTestUtils.setField(service, "mentorAnswers", provider);
        var ids = List.of(1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L);
        when(community.restoreFacts(ids)).thenReturn(List.of(
                fact(1, 10, "NORMAL", null, true),
                fact(2, 10, "NORMAL", null, true),
                fact(3, 11, "NORMAL", null, false),
                fact(4, 12, "MENTOR_QA", null, true),
                fact(5, 12, "MENTOR_QA", 4L, true),
                fact(6, 13, "NORMAL", null, true),
                new RestoreFact(7, 2, 15L, null, 4, 1, null, null, false),
                new RestoreFact(8, 1, 16L, null, 3, 1, 16L, "NORMAL", true)));
        when(targets.requireSubject(TargetType.POST, 13L, false))
                .thenThrow(ContractProblemException.notFound("unavailable"));
        assertEquals(Set.of(1L, 2L, 5L, 7L), service.restorableIds(ids));
        verify(community).restoreFacts(ids);
        verifyNoMoreInteractions(community);
        verify(mentor).restorable(4L);
        verify(targets).requireSubject(TargetType.POST, 10L, false);
        verify(targets).requireSubject(TargetType.POST, 12L, false);
        verify(targets).requireSubject(TargetType.POST, 13L, false);
        verifyNoMoreInteractions(targets);
        assertTrue(service.restorableIds(List.of()).isEmpty());
        verifyNoMoreInteractions(community);
    }

    private static RestoreFact fact(long id, long postId, String type, Long parent, boolean history) {
        return new RestoreFact(id, 1, postId, parent, 4, 1, postId, type, history);
    }
}
