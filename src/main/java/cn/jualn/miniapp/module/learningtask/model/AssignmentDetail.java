package cn.jualn.miniapp.module.learningtask.model;

import cn.jualn.miniapp.module.points.api.LearningCreditAccounting.CreditProjection;
import java.time.LocalDateTime;

public record AssignmentDetail(long assignmentId, long taskId, Long userId, AllocationStatus allocationStatus,
                               AssignmentProgress progress, String displayStatus, long revision, long assignedBy,
                               LocalDateTime assignedAt, LocalDateTime confirmedAt, LocalDateTime firstSubmittedAt,
                               Boolean onTimeFirstSubmission, Long latestSubmissionId, LocalDateTime supplementDeadline,
                               LocalDateTime completedAt, LocalDateTime revokedAt, Long revokedBy,
                               String revocationReason, AssignmentSubject subject, Long confirmedByUserId,
                               String confirmedBindingId, LocalDateTime effectiveFirstDeadline,
                               CreditProjection creditResult, SubmissionWindow firstSubmissionWindow,
                               ReviewCorrectionEvidence latestReviewCorrection, Long carriedForwardFromAssignmentId) {

    public AssignmentDetail(long assignmentId, long taskId, Long userId, AllocationStatus allocationStatus, AssignmentProgress progress,
                            String displayStatus, long revision, long assignedBy, LocalDateTime assignedAt,
                            LocalDateTime confirmedAt, LocalDateTime firstSubmittedAt, Boolean onTimeFirstSubmission,
                            Long latestSubmissionId, LocalDateTime supplementDeadline, LocalDateTime completedAt,
                            LocalDateTime revokedAt, Long revokedBy, String revocationReason, AssignmentSubject subject,
                            Long confirmedByUserId, String confirmedBindingId) {

        this(assignmentId, taskId, userId, allocationStatus, progress, displayStatus, revision, assignedBy,
                assignedAt, confirmedAt, firstSubmittedAt, onTimeFirstSubmission, latestSubmissionId,
                supplementDeadline, completedAt, revokedAt, revokedBy, revocationReason, subject,
                confirmedByUserId, confirmedBindingId, null, null, null, null, null);
    }
}
