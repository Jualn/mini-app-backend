package cn.jualn.miniapp.module.learningtask.web.credit;

import cn.jualn.miniapp.module.learningtask.model.LearningTaskEtags;
import cn.jualn.miniapp.module.learningtask.service.credit.CreditBackfillCommand;
import cn.jualn.miniapp.module.learningtask.service.credit.CreditChangeCommand;
import cn.jualn.miniapp.module.learningtask.service.credit.LearningTaskCreditChanges;
import cn.jualn.miniapp.module.learningtask.web.TaskHttpValues;
import cn.jualn.miniapp.module.learningtask.web.credit.CreditManagementRequest.Apply;
import cn.jualn.miniapp.module.learningtask.web.credit.CreditManagementRequest.Backfill;
import cn.jualn.miniapp.module.learningtask.web.credit.CreditManagementRequest.Preview;
import cn.jualn.miniapp.module.learningtask.web.draft.AdminTaskResponse;
import cn.jualn.miniapp.module.learningtask.web.draft.LearningTaskDraftConverter;
import cn.jualn.miniapp.module.points.api.LearningCreditAccounting.CreditEntry;
import java.math.BigInteger;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class LearningTaskCreditController {
    private static final String TASK = "/v1/admin/learning-tasks/{taskId}";
    private final LearningTaskCreditChanges tasks;
    private final LearningTaskDraftConverter ids;

    public record PreviewResponse(String previewId, String expiresAt, BigInteger pendingCount, BigInteger rejectedCount,
                                  BigInteger creditedCount, BigInteger affectedCount) {}
    public record SkippedAssignmentResponse(String assignmentId, String reason) {}
    public record BackfillResponse(List<CreditEntry> entries, List<SkippedAssignmentResponse> skipped) {}

    @PostMapping(TASK + "/credit-change-preview")
    ResponseEntity<PreviewResponse> preview(@PathVariable String taskId, @RequestBody Preview body,
                                             @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var result = tasks.previewCredit(TaskHttpValues.taskId(taskId), new CreditChangeCommand(body.credit(), body.reason()), key);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .eTag(LearningTaskEtags.task(result.task()))
                .body(new PreviewResponse(result.previewId(), result.expiresAt(), BigInteger.valueOf(result.pendingCount()),
                        BigInteger.valueOf(result.rejectedCount()), BigInteger.valueOf(result.creditedCount()), BigInteger.valueOf(result.affectedCount())));
    }

    @PostMapping(TASK + "/credit-changes")
    ResponseEntity<AdminTaskResponse> apply(@PathVariable String taskId, @RequestBody Apply body,
                                            @RequestHeader(value = "If-Match", required = false) String tag,
                                            @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var task = tasks.applyCredit(TaskHttpValues.taskId(taskId), body.previewId(), tag, key);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).eTag(LearningTaskEtags.task(task)).body(ids.detail(task));
    }

    @PostMapping(TASK + "/credit-backfills")
    ResponseEntity<BackfillResponse> backfill(@PathVariable String taskId, @RequestBody Backfill body,
                                              @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var command = new CreditBackfillCommand(body.assignmentIds(), body.credit(), body.reason());
        var result = tasks.backfillCredit(TaskHttpValues.taskId(taskId), command, key);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new BackfillResponse(result.entries(), result.skipped().stream()
                        .map(row -> new SkippedAssignmentResponse(row.assignmentId(), row.reason())).toList()));
    }
}
