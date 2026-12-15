package cn.jualn.miniapp.module.learningtask;

import cn.jualn.miniapp.module.learningtask.service.access.AssignmentOwnership;
import cn.jualn.miniapp.module.learningtask.service.assignment.LearningAssignmentReads;
import cn.jualn.miniapp.module.learningtask.service.assignment.LearningTaskAssignments;
import cn.jualn.miniapp.module.learningtask.service.credit.LearningCreditFacts;
import cn.jualn.miniapp.module.learningtask.service.credit.LearningTaskCreditChanges;
import cn.jualn.miniapp.module.learningtask.service.draft.LearningTaskDrafts;
import cn.jualn.miniapp.module.learningtask.service.draft.LearningTaskQueries;
import cn.jualn.miniapp.module.learningtask.service.notification.TaskNotices;
import cn.jualn.miniapp.module.learningtask.service.publication.AudiencePreviewState;
import cn.jualn.miniapp.module.learningtask.service.publication.LearningTaskLifecycle;
import cn.jualn.miniapp.module.learningtask.service.publication.LearningTaskPublication;
import cn.jualn.miniapp.module.learningtask.service.receipt.LearningTaskReceipts;
import cn.jualn.miniapp.module.learningtask.service.receipt.LearningTaskStorageJson;
import cn.jualn.miniapp.module.learningtask.service.review.AppealReviewCorrections;
import cn.jualn.miniapp.module.learningtask.service.review.EffectiveReview;
import cn.jualn.miniapp.module.learningtask.service.review.LearningTaskReviews;
import cn.jualn.miniapp.module.learningtask.service.state.LockedTaskState;
import cn.jualn.miniapp.module.learningtask.service.state.TaskSnapshots;
import cn.jualn.miniapp.module.learningtask.service.state.TaskVersions;
import cn.jualn.miniapp.module.learningtask.service.submission.LearningSubmissionReads;
import cn.jualn.miniapp.module.learningtask.service.submission.LearningTaskSubmissions;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;

/** Only real transaction owners and their internal collaborators. Each fixture supplies its own ports. */
@TestConfiguration
@Import({
        LearningTaskDrafts.class,
        LearningTaskQueries.class,
        LearningTaskPublication.class,
        LearningTaskLifecycle.class,
        LearningTaskCreditChanges.class,
        LearningTaskReviews.class,
        AppealReviewCorrections.class,
        LearningTaskAssignments.class,
        LearningAssignmentReads.class,
        LearningTaskSubmissions.class,
        LearningSubmissionReads.class,
        LearningTaskReceipts.class,
        LockedTaskState.class,
        TaskSnapshots.class,
        AudiencePreviewState.class,
        TaskVersions.class,
        LearningCreditFacts.class,
        EffectiveReview.class,
        TaskNotices.class,
        AssignmentOwnership.class,
        LearningTaskStorageJson.class
})
public class LearningTaskUseCases {}
