package cn.jualn.miniapp.module.learningtask.service.submission;

import cn.jualn.miniapp.module.learningtask.mapper.LearningTaskSliceMapper;
import cn.jualn.miniapp.module.learningtask.model.AllocationStatus;
import cn.jualn.miniapp.module.learningtask.model.AssignmentProgress;
import cn.jualn.miniapp.module.learningtask.model.ReviewStatus;
import cn.jualn.miniapp.module.learningtask.model.SubmissionDetail;
import cn.jualn.miniapp.module.learningtask.model.SubmitterSummary;
import cn.jualn.miniapp.module.learningtask.model.TaskSnapshot;
import cn.jualn.miniapp.module.learningtask.model.TaskStatus;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAction;
import cn.jualn.miniapp.module.learningtask.service.assignment.LearningAssignmentQueries;
import cn.jualn.miniapp.module.learningtask.service.assignment.LearningAssignmentReads;
import cn.jualn.miniapp.module.learningtask.service.integration.LearningTaskProviders;
import cn.jualn.miniapp.module.learningtask.service.review.LearningTaskSubmitterSummaryReader;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
public class LearningTaskSubmissionQueries {
    private final LearningSubmissionReads tasks;
    private final LearningAssignmentReads assignments;
    private final LearningTaskProviders providers;
    private final LearningTaskSliceMapper mapper;
    private final LearningAssignmentQueries own;
    private final LearningTaskSubmitterSummaryReader summaries;
    public LearningTaskSubmissionQueries(LearningSubmissionReads tasks, LearningAssignmentReads assignments,LearningTaskProviders providers,LearningTaskSliceMapper mapper,
            LearningAssignmentQueries own,LearningTaskSubmitterSummaryReader summaries) {
        this.tasks=tasks;this.assignments=assignments;this.providers=providers;this.mapper=mapper;this.own=own;this.summaries=summaries;
    }
    public SubmissionPage history(long assignment,int page,int size) {
        long task=own.ownTask(assignment);
        assignments.mine(task,assignment);
        var items=mapper.submissionHistory(assignment,((long)page-1)*size,size).stream()
                .map(id->tasks.ownSubmission(task,assignment,id).submission()).toList();
        return new SubmissionPage(items,page,size,mapper.submissionHistoryCount(assignment));
    }
    public ReviewPage queue(int page,int size,boolean actionable,Long task,String status) {
        providers.authorize(TaskAction.REVIEW_QUEUE,task,null);
        var scope=providers.reviewableTasks();
        var items=mapper.reviewQueue(scope,actionable,task,status,((long)page-1)*size,size).stream()
                .map(tasks::adminSubmission)
                .filter(r->!actionable || r.task().status()==TaskStatus.PUBLISHED
                        && r.assignment().allocationStatus()==AllocationStatus.ACTIVE
                        && r.assignment().progress()==AssignmentProgress.PENDING_REVIEW
                        && java.util.Objects.equals(r.assignment().latestSubmissionId(),r.submission().submissionId())
                        && r.submission().reviewStatus()==ReviewStatus.PENDING_REVIEW)
                .map(this::review).toList();
        return new ReviewPage(items,page,size,mapper.reviewQueueCount(scope,actionable,task,status));
    }

    public ReviewRead detail(long id) {
        return review(tasks.adminSubmission(id));
    }

    private ReviewRead review(TaskSnapshot facts) {
        return new ReviewRead(facts, summaries.read(facts.submission()));
    }

    public record ReviewRead(TaskSnapshot facts, SubmitterSummary submitterSummary) {}
    public record ReviewPage(java.util.List<ReviewRead> items, int page, int pageSize, int totalItems) {}
    public record SubmissionPage(java.util.List<SubmissionDetail> items, int page, int pageSize, int totalItems) {}
}
