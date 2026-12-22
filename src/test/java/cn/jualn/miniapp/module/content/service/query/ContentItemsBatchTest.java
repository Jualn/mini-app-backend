package cn.jualn.miniapp.module.content.service.query;

import cn.jualn.miniapp.module.comment.service.governance.CommentGovernanceService;
import cn.jualn.miniapp.module.content.mapper.AdminContentListRow;
import cn.jualn.miniapp.module.post.api.MentorQuestionFacts.Summary;
import cn.jualn.miniapp.module.post.service.growth.GrowthRecordAccess;
import cn.jualn.miniapp.module.post.service.mentor.MentorQuestions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ContentItemsBatchTest {
    @Test
    void projectsOnlyActualQuestionRowsWithOneBoundedReadAndPreservesOrder() {
        var questions = mock(MentorQuestions.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<MentorQuestions> provider = mock(ObjectProvider.class);
        when(provider.getObject()).thenReturn(questions);
        var summary = new Summary("v1", "ANSWERED", 1, true, OffsetDateTime.parse("2026-12-22T10:00:00+08:00"));
        when(questions.summaries(List.of(1L, 3L))).thenReturn(Map.of(1L, summary));
        var projection = new ContentItems(provider, mock(CommentGovernanceService.class), mock(GrowthRecordAccess.class));
        var items = projection.items(List.of(row(1, "post", "MENTOR_QA"), row(2, "post", "NORMAL"),
                row(3, "post", "MENTOR_QA"), row(1, "comment", "MENTOR_QA")));
        assertEquals(List.of(1L, 2L, 3L, 1L), items.stream().map(AdminContentItem::getId).toList());
        assertEquals(summary, items.get(0).getQaSummary());
        assertNull(items.get(1).getQaSummary());
        assertNull(items.get(2).getQaSummary());
        assertNull(items.get(3).getQaSummary());
        verify(questions).summaries(List.of(1L, 3L));
        verifyNoMoreInteractions(questions);
    }

    @Test
    void ordinaryPageDoesNotResolveQuestionProvider() {
        @SuppressWarnings("unchecked")
        ObjectProvider<MentorQuestions> provider = mock(ObjectProvider.class);
        var projection = new ContentItems(provider, mock(CommentGovernanceService.class), mock(GrowthRecordAccess.class));
        assertEquals(1, projection.items(List.of(row(2, "post", "NORMAL"))).size());
        assertTrue(projection.items(List.of()).isEmpty());
        verifyNoInteractions(provider);
    }

    @Test
    void restoreHintsReadOnlyCandidatesAndDoNotLeakToOtherContentTypes() {
        @SuppressWarnings("unchecked")
        ObjectProvider<MentorQuestions> provider = mock(ObjectProvider.class);
        var comments = mock(CommentGovernanceService.class);
        when(comments.restorableIds(List.of(1L, 2L))).thenReturn(java.util.Set.of(1L));
        var projection = new ContentItems(provider, comments, mock(GrowthRecordAccess.class));
        var first = removed(1, 4);
        var second = removed(2, 4);
        var userRemoved = removed(3, 3);
        var rows = projection.items(List.of(first, row(1, "post", "NORMAL"), second, userRemoved));
        assertEquals(List.of("restore"), rows.get(0).getAvailableActions());
        assertFalse(rows.get(1).getAvailableActions().contains("restore"));
        assertTrue(rows.get(2).getAvailableActions().isEmpty());
        assertTrue(rows.get(3).getAvailableActions().isEmpty());
        verify(comments).restorableIds(List.of(1L, 2L));
        verifyNoMoreInteractions(comments);
    }

    private AdminContentListRow removed(long id, int status) {
        var row = row(id, "comment", null);
        row.setStatus("removed");
        row.setRawStatus(status);
        row.setAuditStatus("approved");
        return row;
    }

    private AdminContentListRow row(long id, String type, String postType) {
        var row = new AdminContentListRow();
        row.setId(id);
        row.setType(type);
        row.setPostType(postType);
        row.setStatus("published");
        return row;
    }
}
