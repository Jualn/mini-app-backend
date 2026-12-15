package cn.jualn.miniapp.module.learningtask.model;

import com.fasterxml.jackson.annotation.JsonInclude;

/** Frozen command receipt. Names, order and null inclusion are part of PERSON_V66 replay. */
public record TaskSnapshot(TaskDetail task, AssignmentDetail assignment, SubmissionDetail submission, AudiencePreview preview,
                     int addedCount, int alreadyAssignedCount,
                     @JsonInclude(JsonInclude.Include.NON_NULL) java.util.Map<String,Object> details) {
    public TaskSnapshot(TaskDetail task, AssignmentDetail assignment, SubmissionDetail submission, AudiencePreview preview, int addedCount,
                  int alreadyAssignedCount) {
        this(task, assignment, submission, preview, addedCount, alreadyAssignedCount, null);
    }
}
