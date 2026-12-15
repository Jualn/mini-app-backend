package cn.jualn.miniapp.module.learningtask.service.review;

import cn.jualn.miniapp.module.learningtask.api.LearningReviewCorrections;
import cn.jualn.miniapp.module.learningtask.api.ReviewCorrectionCommand;
import cn.jualn.miniapp.module.learningtask.mapper.LearningSubmissionMapper;
import cn.jualn.miniapp.module.learningtask.service.integration.LearningTaskProviders;
import cn.jualn.miniapp.module.learningtask.service.state.LockedTaskState;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.missing;

/** The appeal owns its receipt. Recheck the exact person and submission before applying the shared decision. */
@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.REPEATABLE_READ)
public class AppealReviewCorrections implements LearningReviewCorrections {
    private final LockedTaskState state;
    private final LearningSubmissionMapper submissions;
    private final LearningTaskProviders providers;
    private final LearningTaskReviews reviews;

    @Override
    public void correctAppeal(long actor, String person, long taskId, long assignmentId, ReviewCorrectionCommand command) {
        var task = state.task(taskId);
        var assignment = state.assignment(taskId, assignmentId);
        var submission = submissions.lock(command.submissionId());
        if (!person.equals(assignment.getPersonId()) || submission == null || !person.equals(submission.getPersonId())
                || !submission.getAssignmentId().equals(assignmentId) || !submission.getTaskId().equals(taskId))
            throw missing();
        providers.requireIndependentCorrection(actor, submission.getSubmittedByUserId(), person);
        reviews.applyReviewedCorrection(actor, task, assignment, submission, command);
    }
}
