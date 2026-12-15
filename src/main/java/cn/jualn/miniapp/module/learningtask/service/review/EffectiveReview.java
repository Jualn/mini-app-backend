package cn.jualn.miniapp.module.learningtask.service.review;

import cn.jualn.miniapp.module.learningtask.entity.LearningAssignment;
import cn.jualn.miniapp.module.learningtask.entity.LearningSubmission;
import cn.jualn.miniapp.module.learningtask.model.ReviewCorrectionEvidence;
import cn.jualn.miniapp.module.learningtask.service.receipt.LearningTaskStorageJson;
import org.springframework.stereotype.Service;

/** A correction only supersedes the exact submission it addresses. */
@Service
public class EffectiveReview {
    private final LearningTaskStorageJson storage;

    public EffectiveReview(
            LearningTaskStorageJson storage) {
        this.storage = storage;
    }

    public String effectiveReview(LearningAssignment assignment, LearningSubmission submission) {
        var correction = storage.read(assignment.getLatestReviewCorrection(), ReviewCorrectionEvidence.class);
        if (correction == null || !submission.getId().toString().equals(correction.submissionId()))
            return submission.getReviewStatus();
        return switch (correction.decision()) {
            case "APPROVE" -> "APPROVED";
            case "REJECT" -> "REJECTED";
            case "REOPEN" -> "PENDING_REVIEW";
            default -> throw new IllegalStateException("Invalid review correction");
        };
    }
}
