package cn.jualn.miniapp.module.learningtask.web.assignment;

import cn.jualn.miniapp.module.learningtask.model.AssignmentSubject;
import cn.jualn.miniapp.module.learningtask.model.ReviewCorrectionEvidence;
import cn.jualn.miniapp.module.learningtask.model.SubmissionWindow;
import cn.jualn.miniapp.module.learningtask.service.audience.LearningTaskRecipientOptions;
import cn.jualn.miniapp.module.points.api.LearningCreditAccounting.CreditProjection;
import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record AssignmentResponse(String assignmentId, String taskId,
                         AssignmentSubject subject,
                         String allocationStatus, String progress, String displayStatus,
                         String assignedAt, String assignedBy, String confirmedAt, String firstSubmittedAt,
                         Boolean onTimeFirstSubmission,
                         String latestSubmissionId, String supplementDeadline, String completedAt, String revokedAt,
                         String revokedBy, String revocationReason, String confirmedByUserId,
                         String confirmedBindingId, LearningTaskRecipientOptions.Display recipientDisplay,
                         String effectiveFirstDeadline, CreditProjection creditResult, SubmissionWindow firstSubmissionWindow, ReviewCorrectionEvidence latestReviewCorrection, String carriedForwardFromAssignmentId) {
}
