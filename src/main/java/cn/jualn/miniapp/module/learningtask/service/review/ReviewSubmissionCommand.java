package cn.jualn.miniapp.module.learningtask.service.review;

public record ReviewSubmissionCommand(ReviewDecision decision, String reason) {
}
