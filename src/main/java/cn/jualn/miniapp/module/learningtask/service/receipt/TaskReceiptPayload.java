package cn.jualn.miniapp.module.learningtask.service.receipt;

import cn.jualn.miniapp.module.learningtask.model.AssignmentContext;
import cn.jualn.miniapp.module.learningtask.model.AssignmentDetail;
import cn.jualn.miniapp.module.learningtask.model.AudiencePreview;
import cn.jualn.miniapp.module.learningtask.model.SubmissionContext;
import cn.jualn.miniapp.module.learningtask.model.SubmissionDetail;
import cn.jualn.miniapp.module.learningtask.model.TaskDetail;
import cn.jualn.miniapp.module.learningtask.service.publication.PublicationResult;
import com.fasterxml.jackson.annotation.JsonInclude;

/** Frozen command receipt. Names, order and null inclusion are part of PERSON_V66 replay. */
record TaskReceiptPayload(TaskDetail task, AssignmentDetail assignment, SubmissionDetail submission, AudiencePreview preview,
                     int addedCount, int alreadyAssignedCount,
                     @JsonInclude(JsonInclude.Include.NON_NULL) java.util.Map<String,Object> details) {
    static TaskReceiptPayload task(TaskDetail task, java.util.Map<String, Object> details) {
        return new TaskReceiptPayload(task, null, null, null, 0, 0, details);
    }

    static TaskReceiptPayload assignment(AssignmentContext result) {
        return new TaskReceiptPayload(result.task(), result.assignment(), null, null, 0, 0, null);
    }

    static TaskReceiptPayload submission(SubmissionContext result) {
        return new TaskReceiptPayload(result.task(), result.assignment(), result.submission(), null, 0, 0, null);
    }

    static TaskReceiptPayload preview(TaskDetail task, AudiencePreview result) {
        return new TaskReceiptPayload(task, null, null, result, 0, 0, null);
    }

    static TaskReceiptPayload publication(PublicationResult result) {
        return new TaskReceiptPayload(result.task(), null, null, null, result.addedCount(), result.alreadyAssignedCount(), null);
    }

    AssignmentContext assignmentView() {
        return new AssignmentContext(task, assignment);
    }

    SubmissionContext submissionView() {
        return new SubmissionContext(task, assignment, submission);
    }

    PublicationResult publicationResult() {
        return new PublicationResult(task, addedCount, alreadyAssignedCount);
    }
}
