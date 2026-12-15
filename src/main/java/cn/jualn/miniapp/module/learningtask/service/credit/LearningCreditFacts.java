package cn.jualn.miniapp.module.learningtask.service.credit;

import cn.jualn.miniapp.module.learningtask.entity.LearningAssignment;
import cn.jualn.miniapp.module.learningtask.entity.LearningSubmission;
import cn.jualn.miniapp.module.learningtask.entity.LearningTask;
import cn.jualn.miniapp.module.learningtask.model.CreditSelection;
import cn.jualn.miniapp.module.learningtask.model.SubmissionWindow;
import cn.jualn.miniapp.module.learningtask.service.integration.LearningTaskProviders;
import cn.jualn.miniapp.module.learningtask.service.receipt.LearningTaskStorageJson;
import org.springframework.stereotype.Service;

/** Record the effective outcome with original first-submission eligibility. */
@Service
public class LearningCreditFacts {
    private final LearningTaskProviders providers;
    private final LearningTaskStorageJson storage;

    public LearningCreditFacts(
            LearningTaskProviders providers,
            LearningTaskStorageJson storage) {
        this.providers = providers;
        this.storage = storage;
    }

    public void updateCredit(LearningTask task, LearningAssignment assignment, LearningSubmission submission) {
        updateCredit(task, assignment, submission, submission.getReviewStatus());
    }

    public void updateCredit(LearningTask task, LearningAssignment assignment, LearningSubmission submission, String outcome) {
        var credit = storage.credit(task);
        if (credit != null) writeCredit(credit, task, assignment, submission, outcome);
    }

    public void writeCredit(CreditSelection credit, LearningTask task, LearningAssignment assignment, LearningSubmission submission, String outcome) {
        providers.creditFact(credit, assignment.getPersonId(), task.getId(), assignment.getId(), submission.getId(), outcome,
                eligibleForCredit(assignment), assignment.getFirstSubmissionWindow() != null);
    }

    public boolean eligibleForCredit(LearningAssignment assignment) {
        return Boolean.TRUE.equals(assignment.getOnTimeFirstSubmission())
                && (assignment.getFirstSubmissionWindow() == null || Boolean.TRUE.equals(
                storage.read(assignment.getFirstSubmissionWindow(), SubmissionWindow.class).creditEligible()));
    }
}
