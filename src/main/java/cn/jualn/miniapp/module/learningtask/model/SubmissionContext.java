package cn.jualn.miniapp.module.learningtask.model;

/** An attempt and its owning assignment and task representations at the same snapshot. */
public record SubmissionContext(TaskDetail task, AssignmentDetail assignment, SubmissionDetail submission) {}
