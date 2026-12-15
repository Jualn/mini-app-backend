package cn.jualn.miniapp.module.learningtask.model;

/** Assignment facts with the governing task representation used by reads and writes. */
public record AssignmentContext(TaskDetail task, AssignmentDetail assignment) {}
