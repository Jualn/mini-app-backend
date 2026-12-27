package cn.jualn.miniapp.module.learningtask.web.submission;

import cn.jualn.miniapp.module.learningtask.model.SubmitterSummary;
import cn.jualn.miniapp.module.media.service.learning.LearningMaterialService.AttachmentSummary;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import cn.jualn.miniapp.module.learningtask.web.assignment.AssignedTaskResponse;
import cn.jualn.miniapp.module.learningtask.web.assignment.AssignmentResponse;

public record ReviewDetailResponse(AssignedTaskResponse task, AssignmentResponse assignment, SubmissionResponse submission,
                           SubmitterSummary submitterSummary,
                           @JsonInclude(JsonInclude.Include.NON_NULL) List<AttachmentSummary> attachmentSummaries) {
    public ReviewDetailResponse(AssignedTaskResponse task, AssignmentResponse assignment, SubmissionResponse submission,
                                SubmitterSummary submitterSummary) {
        this(task, assignment, submission, submitterSummary, null);
    }
    public ReviewDetailResponse(AssignedTaskResponse task, AssignmentResponse assignment, SubmissionResponse submission) {
        this(task, assignment, submission, new SubmitterSummary("UNAVAILABLE", null));
    }
}
