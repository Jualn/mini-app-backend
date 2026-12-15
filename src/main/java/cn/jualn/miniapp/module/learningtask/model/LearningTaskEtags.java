package cn.jualn.miniapp.module.learningtask.model;

import cn.jualn.miniapp.common.web.StrongEtag;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * A linked Article's availability is part of this representation, not a new TaskDetail state.
 */
public final class LearningTaskEtags {
    private LearningTaskEtags() {
    }

    public static String task(TaskDetail task) {
        return StrongEtag.of(resource(task.articleId(), task.articleAvailability()), task.taskId(), task.revision());
    }

    public static String preview(AudiencePreview preview) {
        return StrongEtag.of("learning-preview-" + preview.canApply() + "-" + preview.alreadyAssignedCount() + "-" + preview.restoringAssignmentCount(), preview.previewId(), 1);
    }

    public static String submission(SubmissionDetail submission) {
        return StrongEtag.of("learning-submission", submission.submissionId(), submission.revision());
    }

    public static String reviewResource(SubmissionContext result) {
        return reviewResource(result, new SubmitterSummary("UNAVAILABLE", null));
    }

    public static String reviewResource(SubmissionContext result,
                                        SubmitterSummary summary) {
        return reviewResource(result.task(), result.assignment(), summary);
    }

    private static String reviewResource(TaskDetail task, AssignmentDetail assignment, SubmitterSummary summary) {
        String value = summary.status() + ":" + summary.displayName();
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return "learning-review-" + assignmentResource(task, assignment) + "-a" + assignment.revision() + "-n" +
                    HexFormat.of().formatHex(md.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }


    public static String review(SubmissionContext result,
                                SubmitterSummary summary) {
        return StrongEtag.of(reviewResource(result, summary), result.submission().submissionId(), result.submission().revision());
    }

    public static String review(TaskDetail task, AssignmentDetail assignment, SubmissionDetail submission,
                                SubmitterSummary summary) {
        return StrongEtag.of(reviewResource(task, assignment, summary), submission.submissionId(), submission.revision());
    }

    public static String review(SubmissionContext result) {
        return StrongEtag.of(reviewResource(result), result.submission().submissionId(), result.submission().revision());
    }

    public static String resource(Long articleId, String availability) {
        return articleId == null ? "learning-task" : "learning-task-a" + articleId + "-" + availability;
    }

    public static String assignmentResource(TaskDetail task, AssignmentDetail assignment) {
        String representation = task.status() + ":" + task.configurationVersion() + ":" + assignment.displayStatus();
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(representation.getBytes(StandardCharsets.UTF_8));
            return "learning-assignment-" + HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    public static String assignment(TaskDetail task, AssignmentDetail assignment) {
        return StrongEtag.of(assignmentResource(task, assignment), assignment.assignmentId(), assignment.revision());
    }
}
