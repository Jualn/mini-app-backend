package cn.jualn.miniapp.module.learningtask.web.credit;

import cn.jualn.miniapp.module.learningtask.model.LearningTaskEtags;
import cn.jualn.miniapp.module.learningtask.service.credit.CreditBackfillCommand;
import cn.jualn.miniapp.module.learningtask.service.credit.CreditChangeCommand;
import cn.jualn.miniapp.module.learningtask.service.credit.LearningTaskCreditChanges;
import cn.jualn.miniapp.module.learningtask.web.draft.LearningTaskDraftConverter;
import cn.jualn.miniapp.module.learningtask.web.draft.LearningTaskDraftJson;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.invalid;

@RestController
@RequiredArgsConstructor
public class LearningTaskCreditController {
    private static final String TASK = "/v1/admin/learning-tasks/{taskId}";
    private final LearningTaskCreditChanges tasks;
    private final LearningTaskDraftConverter ids;

    @PostMapping(TASK + "/credit-change-preview")
    ResponseEntity<?> preview(@PathVariable String taskId, @RequestBody JsonNode body,
                              @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        fields(body, Set.of("credit", "reason"));
        if (!body.has("credit")) throw invalid("credit");
        var credit = body.hasNonNull("credit") ? LearningTaskDraftJson.credit(body.get("credit")) : null;
        var result = tasks.previewCredit(ids.taskId(taskId), new CreditChangeCommand(credit, reason(body)), key);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .eTag(LearningTaskEtags.task(result.task())).body(result.details());
    }

    @PostMapping(TASK + "/credit-changes")
    ResponseEntity<?> apply(@PathVariable String taskId, @RequestBody JsonNode body,
                            @RequestHeader(value = "If-Match", required = false) String tag,
                            @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        fields(body, Set.of("previewId"));
        var preview = body.path("previewId").textValue();
        if (preview == null || preview.isBlank() || preview.length() > 128) throw invalid("previewId");
        var task = tasks.applyCredit(ids.taskId(taskId), preview, tag, key).task();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).eTag(LearningTaskEtags.task(task)).body(ids.detail(task));
    }

    @PostMapping(TASK + "/credit-backfills")
    ResponseEntity<?> backfill(@PathVariable String taskId, @RequestBody JsonNode body,
                               @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        fields(body, Set.of("assignmentIds", "credit", "reason"));
        var input = body.path("assignmentIds");
        if (!input.isArray() || input.isEmpty() || input.size() > 500) throw invalid("assignmentIds");
        var assignmentIds = new LinkedHashSet<Long>();
        for (var value : input) {
            if (!value.isTextual() || !assignmentIds.add(ids.taskId(value.textValue()))) throw invalid("assignmentIds");
        }
        var command = new CreditBackfillCommand(List.copyOf(assignmentIds), LearningTaskDraftJson.credit(body.path("credit")), reason(body));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(tasks.backfillCredit(ids.taskId(taskId), command, key).details());
    }

    private static void fields(JsonNode body, Set<String> fields) {
        if (!body.isObject()) throw invalid("body");
        body.fieldNames().forEachRemaining(field -> { if (!fields.contains(field)) throw invalid(field); });
    }

    private static String reason(JsonNode body) {
        String reason = body.path("reason").textValue();
        if (reason == null || reason.isBlank() || reason.codePointCount(0, reason.length()) > 2000) throw invalid("reason");
        return reason;
    }
}
