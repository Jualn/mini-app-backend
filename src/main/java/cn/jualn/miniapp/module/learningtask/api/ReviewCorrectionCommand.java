package cn.jualn.miniapp.module.learningtask.api;

public record ReviewCorrectionCommand(long submissionId, String decision, String reason) {
}
