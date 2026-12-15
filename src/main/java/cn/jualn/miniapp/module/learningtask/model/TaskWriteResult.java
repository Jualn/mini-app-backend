package cn.jualn.miniapp.module.learningtask.model;

/** Workflow result assembled while transaction owners still hold the current task state. */
public record TaskWriteResult(TaskDetail task, AssignmentDetail assignment, SubmissionDetail submission,
                              AudiencePreview preview, int addedCount, int alreadyAssignedCount) {
}
