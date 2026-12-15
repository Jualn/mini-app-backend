package cn.jualn.miniapp.module.learningtask.web.submission;

import cn.jualn.miniapp.module.learningtask.model.SubmitterSummary;
import cn.jualn.miniapp.module.learningtask.web.assignment.AssignedTaskResponse;
import cn.jualn.miniapp.module.learningtask.web.assignment.AssignmentResponse;

public record ReviewDetailResponse(AssignedTaskResponse task, AssignmentResponse assignment, SubmissionResponse submission,
                           SubmitterSummary submitterSummary) {
    public ReviewDetailResponse(AssignedTaskResponse task, AssignmentResponse assignment, SubmissionResponse submission) {
        this(task, assignment, submission, new SubmitterSummary("UNAVAILABLE", null));
    }
}
