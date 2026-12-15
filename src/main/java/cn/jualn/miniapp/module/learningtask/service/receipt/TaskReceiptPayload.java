package cn.jualn.miniapp.module.learningtask.service.receipt;

import cn.jualn.miniapp.module.learningtask.model.AssignmentDetail;
import cn.jualn.miniapp.module.learningtask.model.AudiencePreview;
import cn.jualn.miniapp.module.learningtask.model.SubmissionDetail;
import cn.jualn.miniapp.module.learningtask.model.TaskDetail;
import cn.jualn.miniapp.module.learningtask.model.TaskWriteResult;
import com.fasterxml.jackson.annotation.JsonInclude;

/** Frozen command receipt. Names, order and null inclusion are part of PERSON_V66 replay. */
record TaskReceiptPayload(TaskDetail task, AssignmentDetail assignment, SubmissionDetail submission, AudiencePreview preview,
                     int addedCount, int alreadyAssignedCount,
                     @JsonInclude(JsonInclude.Include.NON_NULL) java.util.Map<String,Object> details) {
    static TaskReceiptPayload from(TaskWriteResult result, java.util.Map<String, Object> details) {
        return new TaskReceiptPayload(result.task(), result.assignment(), result.submission(),
                result.preview(), result.addedCount(), result.alreadyAssignedCount(), details);
    }

    TaskWriteResult result() {
        return new TaskWriteResult(task, assignment, submission, preview, addedCount, alreadyAssignedCount);
    }
}
