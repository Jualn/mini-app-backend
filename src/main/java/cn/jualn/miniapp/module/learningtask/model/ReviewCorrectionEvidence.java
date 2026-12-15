package cn.jualn.miniapp.module.learningtask.model;

public record ReviewCorrectionEvidence(String correctionId, String submissionId, String actorUserId,
                                       java.time.OffsetDateTime decidedAt, String decision, String reason) {
}
