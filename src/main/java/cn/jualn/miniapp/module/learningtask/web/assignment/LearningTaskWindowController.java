package cn.jualn.miniapp.module.learningtask.web.assignment;

import cn.jualn.miniapp.module.learningtask.api.ReviewCorrectionCommand;
import cn.jualn.miniapp.module.learningtask.model.ReviewCorrectionEvidence;
import cn.jualn.miniapp.module.learningtask.model.SubmissionWindow;
import cn.jualn.miniapp.module.learningtask.service.assignment.LearningTaskAssignments;
import cn.jualn.miniapp.module.learningtask.service.review.LearningTaskReviews;
import cn.jualn.miniapp.module.learningtask.web.TaskHttpValues;
import cn.jualn.miniapp.module.learningtask.web.assignment.AssignmentManagementRequest.Correction;
import cn.jualn.miniapp.module.learningtask.web.assignment.AssignmentManagementRequest.Window;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class LearningTaskWindowController {
    private final LearningTaskAssignments tasks;
    private final LearningTaskReviews reviews;
    private final LearningAssignmentConverter converter;

    public record WindowResponse(AssignmentResponse assignment, SubmissionWindow window) {}
    public record CorrectionResponse(AssignmentResponse assignment, ReviewCorrectionEvidence correction) {}

    @PostMapping("/v1/admin/learning-tasks/{taskId}/assignments/{assignmentId}/submission-windows")
    ResponseEntity<WindowResponse> window(@PathVariable String taskId, @PathVariable String assignmentId, @RequestBody Window body,
                             @RequestHeader(value = "If-Match", required = false) String tag,
                             @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var command = new SubmissionWindow(body.kind(), body.endsAt(), body.creditEligible(), body.reason());
        var result = tasks.window(TaskHttpValues.taskId(taskId), TaskHttpValues.taskId(assignmentId), command, tag, key);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new WindowResponse(converter.assignment(result.assignment()), command));
    }

    @PostMapping("/v1/admin/learning-tasks/{taskId}/assignments/{assignmentId}/review-corrections")
    ResponseEntity<CorrectionResponse> correct(@PathVariable String taskId, @PathVariable String assignmentId, @RequestBody Correction body,
                              @RequestHeader(value = "If-Match", required = false) String tag,
                              @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var command = new ReviewCorrectionCommand(body.submissionId(), body.decision(), body.reason());
        var result = reviews.correct(TaskHttpValues.taskId(taskId), TaskHttpValues.taskId(assignmentId), command, tag, key);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new CorrectionResponse(converter.assignment(result.assignment()),
                        result.assignment().latestReviewCorrection()));
    }

}
