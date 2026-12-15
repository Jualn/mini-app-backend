package cn.jualn.miniapp.module.learningtask.model;

import java.time.LocalDateTime;
import java.util.List;

public record SubmissionDetail(long submissionId, long assignmentId, int attempt, String text, List<Long> fileIds,
                         LocalDateTime confirmedAt, LocalDateTime submittedAt, ReviewStatus reviewStatus,
                         LocalDateTime reviewedAt, Long reviewedBy, String reviewReason, long revision,
                         long submittedByUserId, AssignmentSubject subject, String bindingId) {
    public SubmissionDetail {
        fileIds = fileIds == null ? List.of() : List.copyOf(fileIds);
    }
}
