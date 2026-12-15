package cn.jualn.miniapp.module.learningtask.web.submission;

import cn.jualn.miniapp.module.learningtask.model.AssignmentSubject;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record SubmissionResponse(String submissionId, String assignmentId, int attempt, String kind, String text,
                         List<String> fileIds,
                         String confirmedAt, String submittedAt, String reviewStatus, String reviewedAt,
                         String reviewedBy, String reviewReason, String submittedByUserId,
                         AssignmentSubject subject, String bindingId) {
}
