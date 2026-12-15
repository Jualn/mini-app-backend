package cn.jualn.miniapp.module.learningtask.web.submission;

import cn.jualn.miniapp.module.learningtask.model.LearningTaskEtags;
import cn.jualn.miniapp.module.learningtask.model.ReviewStatus;
import cn.jualn.miniapp.module.learningtask.model.SubmissionContext;
import cn.jualn.miniapp.module.learningtask.model.SubmissionDetail;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAction;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAuthority;
import cn.jualn.miniapp.module.learningtask.service.assignment.LearningAssignmentQueries;
import cn.jualn.miniapp.module.learningtask.service.review.LearningTaskReviews;
import cn.jualn.miniapp.module.learningtask.service.review.ReviewSubmissionCommand;
import cn.jualn.miniapp.module.learningtask.service.submission.LearningSubmissionReads;
import cn.jualn.miniapp.module.learningtask.service.submission.LearningTaskSubmissionQueries;
import cn.jualn.miniapp.module.learningtask.service.submission.LearningTaskSubmissions;
import cn.jualn.miniapp.module.learningtask.service.submission.SubmitMaterialCommand;
import cn.jualn.miniapp.module.learningtask.web.TaskHttpValues;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.invalid;

@RestController
public class LearningTaskSubmissionController {
    private final LearningSubmissionReads tasks;
    private final LearningTaskSubmissions submissions;
    private final LearningTaskReviews reviews;
    private final TaskAuthority authority;
    private final LearningAssignmentQueries own;
    private final LearningTaskSubmissionQueries queries;
    private final LearningSubmissionConverter converter;

    public LearningTaskSubmissionController(LearningSubmissionReads tasks, LearningTaskSubmissions submissions, LearningTaskReviews reviews, TaskAuthority authority, LearningAssignmentQueries own,
                                            LearningTaskSubmissionQueries queries, LearningSubmissionConverter converter) {
        this.tasks = tasks;
        this.submissions = submissions;
        this.reviews = reviews;
        this.authority = authority;
        this.own = own;
        this.queries = queries;
        this.converter = converter;
    }

    @ModelAttribute
    public void authorizeEntry(HttpServletRequest request) {
        boolean admin = request.getRequestURI().startsWith(request.getContextPath() + "/v1/admin/");
        this.authority.authorize(admin ? ("POST".equals(request.getMethod()) ? TaskAction.REVIEW : TaskAction.REVIEW_READ)
                : ("POST".equals(request.getMethod()) ? TaskAction.SUBMIT : TaskAction.MY_READ), null, null);
    }

    @PostMapping("/v1/users/me/learning-task-assignments/{assignmentId}/submissions")
    public ResponseEntity<SubmissionResponse> submit(@PathVariable String assignmentId, @RequestBody LearningTaskSubmissionRequest.Material body,
                                                                 @RequestHeader(value = "If-Match", required = false) String tag, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        long assignment = TaskHttpValues.taskId(assignmentId), task = own.ownTask(assignment);
        var result = submissions.submit(task, assignment, new SubmitMaterialCommand(body.text(), body.fileIds().stream().map(TaskHttpValues::taskId).toList(), body.confirmed(), body.acknowledgedConfigurationVersion()), tag, key);
        return ResponseEntity.created(URI.create("/v1/users/me/learning-task-assignments/" + assignment + "/submissions/" + result.submission().submissionId()))
                .cacheControl(CacheControl.noStore()).eTag(LearningTaskEtags.submission(result.submission())).body(converter.submission(result.submission()));
    }

    @GetMapping("/v1/users/me/learning-task-assignments/{assignmentId}/submissions")
    public ResponseEntity<SubmissionPageResponse> history(@PathVariable String assignmentId,
                                                                      @RequestParam(defaultValue = "1") String page, @RequestParam(defaultValue = "20") String pageSize) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(converter.history(queries.history(TaskHttpValues.taskId(assignmentId), number(page, Integer.MAX_VALUE), number(pageSize, 100))));
    }

    @GetMapping("/v1/users/me/learning-task-assignments/{assignmentId}/submissions/{submissionId}")
    public ResponseEntity<SubmissionResponse> mine(@PathVariable String assignmentId, @PathVariable String submissionId) {
        long assignment = TaskHttpValues.taskId(assignmentId), task = own.ownTask(assignment);
        return submission(tasks.ownSubmission(task, assignment, TaskHttpValues.taskId(submissionId)).submission());
    }

    @GetMapping("/v1/admin/learning-task-submissions")
    public ResponseEntity<ReviewPageResponse> queue(@RequestParam(defaultValue = "1") String page, @RequestParam(defaultValue = "20") String pageSize,
                                                                @RequestParam(defaultValue = "true") String actionable, @RequestParam(required = false) String taskId, @RequestParam(required = false) String reviewStatus) {
        if (!"true".equals(actionable) && !"false".equals(actionable)) throw invalid("actionable");
        if (reviewStatus != null) try {
            ReviewStatus.valueOf(reviewStatus);
        } catch (IllegalArgumentException failure) {
            throw invalid("reviewStatus");
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(converter.queue(queries.queue(number(page, Integer.MAX_VALUE), number(pageSize, 100),
                Boolean.parseBoolean(actionable), taskId == null ? null : TaskHttpValues.taskId(taskId), reviewStatus)));
    }

    @GetMapping("/v1/admin/learning-task-submissions/{submissionId}")
    public ResponseEntity<ReviewDetailResponse> detail(@PathVariable String submissionId) {
        var result = queries.detail(TaskHttpValues.taskId(submissionId));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).eTag(LearningTaskEtags.review(result.facts().task(), result.facts().assignment(), result.facts().submission(), result.submitterSummary())).body(converter.review(result));
    }

    @PostMapping("/v1/admin/learning-task-submissions/{submissionId}:review")
    public ResponseEntity<SubmissionResponse> review(@PathVariable String submissionId, @RequestBody LearningTaskSubmissionRequest.Review body,
                                                                 @RequestHeader(value = "If-Match", required = false) String tag, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var linked = tasks.adminSubmission(TaskHttpValues.taskId(submissionId));
        return submission(reviews.review(linked.task().taskId(), linked.assignment().assignmentId(), linked.submission().submissionId(),
                new ReviewSubmissionCommand(body.decision(), body.reason()), tag, key));
    }

    private ResponseEntity<SubmissionResponse> submission(SubmissionContext result) {
        return submission(result.submission());
    }

    private ResponseEntity<SubmissionResponse> submission(SubmissionDetail result) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).eTag(LearningTaskEtags.submission(result)).body(converter.submission(result));
    }

    private int number(String value, int maximum) {
        try {
            int n = Integer.parseInt(value);
            if (n < 1 || n > maximum) throw invalid("query");
            return n;
        } catch (NumberFormatException failure) {
            throw invalid("query");
        }
    }
}
