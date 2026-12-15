package cn.jualn.miniapp.module.learningtask.web.assignment;

import cn.jualn.miniapp.module.learningtask.api.ReviewCorrectionCommand;
import cn.jualn.miniapp.module.learningtask.model.SubmissionWindow;
import cn.jualn.miniapp.module.learningtask.service.assignment.LearningTaskAssignments;
import cn.jualn.miniapp.module.learningtask.service.review.LearningTaskReviews;
import cn.jualn.miniapp.module.learningtask.web.draft.LearningTaskDraftConverter;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.invalid;

@RestController
@RequiredArgsConstructor
public class LearningTaskWindowController {
    private final LearningTaskAssignments tasks;
    private final LearningTaskReviews reviews;
    private final LearningTaskDraftConverter ids;
    private final LearningAssignmentConverter converter;

    @PostMapping("/v1/admin/learning-tasks/{taskId}/assignments/{assignmentId}/submission-windows")
    ResponseEntity<?> window(@PathVariable String taskId, @PathVariable String assignmentId, @RequestBody JsonNode body,
                             @RequestHeader(value = "If-Match", required = false) String tag,
                             @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var command = parse(body);
        var result = tasks.window(ids.taskId(taskId), ids.taskId(assignmentId), command, tag, key);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(Map.of("assignment", converter.assignment(result.assignment()), "window", command));
    }

    @PostMapping("/v1/admin/learning-tasks/{taskId}/assignments/{assignmentId}/review-corrections")
    ResponseEntity<?> correct(@PathVariable String taskId, @PathVariable String assignmentId, @RequestBody JsonNode body,
                              @RequestHeader(value = "If-Match", required = false) String tag,
                              @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var fields = Set.of("submissionId", "decision", "reason");
        body.fieldNames().forEachRemaining(field -> { if (!fields.contains(field)) throw invalid(field); });
        var decision = body.path("decision").asText();
        if (!Set.of("APPROVE", "REJECT", "REOPEN").contains(decision)) throw invalid("decision");
        if (!body.path("submissionId").isTextual()) throw invalid("submissionId");
        var command = new ReviewCorrectionCommand(
                ids.taskId(body.path("submissionId").asText()), decision, reason(body));
        var result = reviews.correct(ids.taskId(taskId), ids.taskId(assignmentId), command, tag, key);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(Map.of("assignment", converter.assignment(result.assignment()),
                        "correction", result.assignment().latestReviewCorrection()));
    }

    private static String reason(JsonNode body) {
        var reason = body.path("reason").textValue();
        if (reason == null || reason.isBlank() || reason.codePointCount(0, reason.length()) > 2000)
            throw invalid("reason");
        return reason;
    }

    private static SubmissionWindow parse(JsonNode body) {
        String kind = body.path("kind").asText();
        boolean first = "FIRST_SUBMISSION".equals(kind);
        if (!first && !"REVIEW_DELAY_SUPPLEMENT".equals(kind)) throw invalid("kind");
        var fields = first ? Set.of("kind", "endsAt", "reason", "creditEligible") : Set.of("kind", "endsAt", "reason");
        body.fieldNames().forEachRemaining(field -> { if (!fields.contains(field)) throw invalid(field); });
        if (!body.path("endsAt").isTextual()) throw invalid("endsAt");
        var reason = reason(body);
        if (first && !body.path("creditEligible").isBoolean()) throw invalid("creditEligible");
        try {
            return new SubmissionWindow(kind, OffsetDateTime.parse(body.path("endsAt").textValue()),
                    first ? body.path("creditEligible").booleanValue() : null, reason);
        } catch (DateTimeParseException failure) {
            throw invalid("endsAt");
        }
    }
}
