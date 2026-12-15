package cn.jualn.miniapp.module.learningtask.api;

/**
 * Called by Points inside the appeal transaction; no independent commit.
 */
public interface LearningReviewCorrections {
    void correctAppeal(long actor, String person, long taskId, long assignmentId, ReviewCorrectionCommand command);
}
