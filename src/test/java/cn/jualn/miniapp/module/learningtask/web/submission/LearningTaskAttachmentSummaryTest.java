package cn.jualn.miniapp.module.learningtask.web.submission;

import cn.jualn.miniapp.config.JacksonConfig;
import cn.jualn.miniapp.module.learningtask.mapper.LearningTaskSliceMapper;
import cn.jualn.miniapp.module.learningtask.model.*;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAuthority;
import cn.jualn.miniapp.module.learningtask.service.assignment.LearningAssignmentQueries;
import cn.jualn.miniapp.module.learningtask.service.assignment.LearningAssignmentReads;
import cn.jualn.miniapp.module.learningtask.service.review.LearningTaskSubmitterSummaryReader;
import cn.jualn.miniapp.module.learningtask.service.submission.LearningSubmissionReads;
import cn.jualn.miniapp.module.learningtask.service.submission.LearningTaskSubmissionQueries;
import cn.jualn.miniapp.module.media.mapper.LearningMaterialMapper;
import cn.jualn.miniapp.module.media.service.learning.LearningMaterialService;
import cn.jualn.miniapp.module.media.service.learning.LearningMaterialStorage;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LearningTaskAttachmentSummaryTest {
    private final LearningSubmissionReads reads = mock(LearningSubmissionReads.class);
    private final LearningTaskSliceMapper slice = mock(LearningTaskSliceMapper.class);
    private final TaskAuthority authority = mock(TaskAuthority.class);
    private final LearningMaterialMapper media = mock(LearningMaterialMapper.class);
    private final LearningMaterialStorage storage = mock(LearningMaterialStorage.class);
    private final LearningTaskSubmitterSummaryReader names = mock(LearningTaskSubmitterSummaryReader.class);
    private final LearningTaskSubmissionQueries queries = new LearningTaskSubmissionQueries(reads,
            mock(LearningAssignmentReads.class), authority, slice, mock(LearningAssignmentQueries.class), names,
            new LearningMaterialService(media, storage, mock(PlatformTransactionManager.class), Clock.systemUTC()));

    private SubmissionContext context(List<Long> ids) {
        var submission = new SubmissionDetail(81L, 91L, 1, null, ids, null,
                LocalDateTime.of(2026,12,22,12,0), ReviewStatus.PENDING_REVIEW,
                null, null, null, 1L, 42L, AssignmentSubject.account(42L), null);
        return new SubmissionContext(null, null, submission);
    }

    @Test
    void detailReadsBoundMetadataOnceInOriginalFileOrderWithoutStorage() {
        var facts = context(List.of(3L, 2L, 1L));
        when(reads.adminSubmission(81L)).thenReturn(facts);
        when(media.boundAttachmentFacts(91L, 81L, facts.submission().fileIds())).thenReturn(List.of(
                new LearningMaterialMapper.AttachmentFact(1L, "PDF", "application/pdf", 512),
                new LearningMaterialMapper.AttachmentFact(3L, "IMAGE", "image/png", 1024)));

        var result = queries.detail(81L);
        assertEquals(List.of("3", "1"), result.attachmentSummaries().stream()
                .map(LearningMaterialService.AttachmentSummary::fileId).toList());
        assertEquals("IMAGE", result.attachmentSummaries().get(0).kind());
        assertEquals(512, result.attachmentSummaries().get(1).sizeBytes());
        assertEquals(List.of(3L, 2L, 1L), result.facts().submission().fileIds());
        verify(media).boundAttachmentFacts(91L, 81L, List.of(3L, 2L, 1L));
        verifyNoMoreInteractions(media);
        verifyNoInteractions(storage);
    }

    @Test
    void emptyDetailAndQueueNeverReadMediaAndDeniedDetailFailsBeforeMedia() {
        when(reads.adminSubmission(81L)).thenReturn(context(List.of()));
        assertEquals(List.of(), queries.detail(81L).attachmentSummaries());
        when(slice.reviewQueue(null, false, null, null, 0L, 20)).thenReturn(List.of(81L));
        var queued = queries.queue(1,20,false,null,null);
        assertEquals(1, queued.items().size());
        assertNull(queued.items().get(0).attachmentSummaries());

        when(reads.adminSubmission(99L)).thenThrow(new IllegalStateException("denied"));
        assertThrows(IllegalStateException.class, () -> queries.detail(99L));
        verifyNoInteractions(media, storage);
    }

    @Test
    void wireSuppressesQueueFieldButPreservesEmptyDetailAndSafeSummary() {
        var json = new JacksonConfig().objectMapper(new Jackson2ObjectMapperBuilder());
        var summary = new LearningMaterialService.AttachmentSummary("3", "IMAGE", "image/png", 1024);
        var queued = json.valueToTree(new ReviewDetailResponse(null,null,null,null));
        var empty = json.valueToTree(new ReviewDetailResponse(null,null,null,null,List.of()));
        var detail = json.valueToTree(new ReviewDetailResponse(null,null,null,null,List.of(summary)));
        assertFalse(queued.has("attachmentSummaries"));
        assertTrue(empty.path("attachmentSummaries").isArray());
        assertEquals(0,empty.path("attachmentSummaries").size());
        assertEquals(4,detail.path("attachmentSummaries").get(0).size());
        assertEquals("IMAGE",detail.path("attachmentSummaries").get(0).path("kind").asText());
        assertFalse(detail.path("attachmentSummaries").get(0).has("url"));
    }
}
