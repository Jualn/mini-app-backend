package cn.jualn.miniapp.module.learningtask.web.publication;

import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.learningtask.model.LearningTaskEtags;
import cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems;
import cn.jualn.miniapp.module.learningtask.model.PreviewMember;
import cn.jualn.miniapp.module.learningtask.model.PublicationPurpose;
import cn.jualn.miniapp.module.learningtask.model.TaskSnapshot;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAction;
import cn.jualn.miniapp.module.learningtask.service.audience.LearningTaskRecipientDisplays;
import cn.jualn.miniapp.module.learningtask.service.integration.LearningTaskProviders;
import cn.jualn.miniapp.module.learningtask.service.publication.AdjustDeadlineCommand;
import cn.jualn.miniapp.module.learningtask.service.publication.ApplyPreviewCommand;
import cn.jualn.miniapp.module.learningtask.service.publication.LearningTaskLifecycle;
import cn.jualn.miniapp.module.learningtask.service.publication.LearningTaskPublication;
import cn.jualn.miniapp.module.learningtask.service.publication.PreviewAudienceCommand;
import cn.jualn.miniapp.module.learningtask.web.draft.AdminTaskResponse;
import cn.jualn.miniapp.module.learningtask.web.draft.LearningTaskDraftConverter;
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

@RestController
@lombok.RequiredArgsConstructor
public class LearningTaskPublicationController {
    private final LearningTaskPublication tasks;
    private final LearningTaskLifecycle lifecycle;
    private final LearningTaskProviders providers;
    private final LearningTaskDraftConverter drafts;
    private final LearningPublicationConverter converter;
    private final LearningTaskRecipientDisplays recipientDisplays;

    @ModelAttribute
    public void authorizeEntry(HttpServletRequest request) {
        String path = request.getRequestURI();
        TaskAction action;
        if (path.contains("/audience-previews")) action = TaskAction.PREVIEW;
        else if (path.endsWith(":publish")) action = TaskAction.PUBLISH;
        else if (path.endsWith(":adjust-deadline")) action = TaskAction.DEADLINE;
        else if (path.endsWith(":cancel")) action = TaskAction.CANCEL;
        else if (path.endsWith(":close")) action = TaskAction.CLOSE;
        else action = TaskAction.ADD;
        providers.authorize(action, null, null);
    }

    @PostMapping("/v1/admin/learning-tasks/{taskId}/audience-previews")
    public ResponseEntity<AudiencePreviewResponse> preview(@PathVariable String taskId, @RequestBody PreviewAudienceRequest request,
                                                               @RequestHeader(value = "If-Match", required = false) String tag, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var result = tasks.preview(drafts.taskId(taskId), new PreviewAudienceCommand(request.purpose(), drafts.audience(request.audience()), drafts.local(request.newAssignmentDeadline()), request.restoreUnstartedRevoked()), tag, key).preview();
        return ResponseEntity.created(URI.create("/v1/admin/learning-tasks/" + taskId + "/audience-previews/" + result.previewId()))
                .cacheControl(CacheControl.noStore()).eTag(LearningTaskEtags.preview(result)).body(converter.preview(result));
    }

    @PostMapping("/v1/admin/learning-tasks/{taskId}:publish")
    public ResponseEntity<AdminTaskResponse> publish(@PathVariable String taskId, @RequestBody ApplyPreviewRequest request,
                                                              @RequestHeader(value = "If-Match", required = false) String tag, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var result = tasks.apply(drafts.taskId(taskId), new ApplyPreviewCommand(drafts.taskId(request.previewId()), request.reason(), drafts.local(request.newAssignmentDeadline()), request.restoreUnstartedRevoked()), PublicationPurpose.PUBLISH, tag, key).task();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).eTag(LearningTaskEtags.task(result)).body(drafts.detail(result));
    }

    @GetMapping("/v1/admin/learning-tasks/{taskId}/audience-previews/{previewId}")
    public ResponseEntity<AudiencePreviewResponse> preview(@PathVariable String taskId, @PathVariable String previewId) {
        var result = tasks.preview(drafts.taskId(taskId), drafts.taskId(previewId)).preview();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).eTag(LearningTaskEtags.preview(result)).body(converter.preview(result));
    }

    @GetMapping("/v1/admin/learning-tasks/{taskId}/audience-previews/{previewId}/members")
    public ResponseEntity<PreviewMembersResponse> members(@PathVariable String taskId, @PathVariable String previewId,
                                                                         @RequestParam(defaultValue = "1") String page, @RequestParam(defaultValue = "20") String pageSize) {
        long task = drafts.taskId(taskId);
        var result = tasks.previewMembers(task, drafts.taskId(previewId), number(page, Integer.MAX_VALUE), number(pageSize, 100));
        long actor = providers.authorize(TaskAction.PREVIEW, task, null);
        var displays = recipientDisplays.previews(actor, task, result.items().stream().map(PreviewMember::subject).toList());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new PreviewMembersResponse(
                result.items().stream().map(member -> converter.audienceMember(member, displays.get(member.subject().key()))).toList(),
                result.page(), result.pageSize(), result.totalItems()));
    }

    @PostMapping("/v1/admin/learning-tasks/{taskId}/assignments")
    public ResponseEntity<AdminTaskResponse> add(@PathVariable String taskId, @RequestBody ApplyPreviewRequest request,
                                                          @RequestHeader(value = "If-Match", required = false) String tag, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return taskResponse(tasks.apply(drafts.taskId(taskId), new ApplyPreviewCommand(drafts.taskId(request.previewId()), request.reason(), drafts.local(request.newAssignmentDeadline()), request.restoreUnstartedRevoked()), PublicationPurpose.ADD, tag, key));
    }

    @PostMapping("/v1/admin/learning-tasks/{taskId}:adjust-deadline")
    public ResponseEntity<AdminTaskResponse> deadline(@PathVariable String taskId, @RequestBody TaskLifecycleRequest request,
                                                               @RequestHeader(value = "If-Match", required = false) String tag, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        if (request.firstDeadline() == null) {
            throw LearningTaskProblems.invalid("firstDeadline");
        }
        return taskResponse(lifecycle.deadline(drafts.taskId(taskId), new AdjustDeadlineCommand(request.firstDeadline().atZoneSameInstant(TimeConfig.BUSINESS_ZONE).toLocalDateTime(), request.reason()), tag, key));
    }

    @PostMapping("/v1/admin/learning-tasks/{taskId}:cancel")
    public ResponseEntity<AdminTaskResponse> cancel(@PathVariable String taskId, @RequestBody TaskLifecycleRequest request,
                                                             @RequestHeader(value = "If-Match", required = false) String tag, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        if (request.firstDeadline() != null) {
            throw LearningTaskProblems.invalid("body");
        }
        return taskResponse(lifecycle.cancel(drafts.taskId(taskId), request.reason(), tag, key));
    }

    @PostMapping("/v1/admin/learning-tasks/{taskId}:close")
    public ResponseEntity<AdminTaskResponse> close(@PathVariable String taskId,
                                                            @RequestHeader(value = "If-Match", required = false) String tag, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return taskResponse(lifecycle.close(drafts.taskId(taskId), tag, key));
    }

    private ResponseEntity<AdminTaskResponse> taskResponse(TaskSnapshot result) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).eTag(LearningTaskEtags.task(result.task())).body(drafts.detail(result.task()));
    }

    private int number(String value, int maximum) {
        try {
            int number = Integer.parseInt(value);
            if (number < 1 || number > maximum) {
                throw invalid("query");
            }
            return number;
        } catch (NumberFormatException failure) {
            throw invalid("query");
        }
    }

    private cn.jualn.miniapp.common.exception.ContractProblemException invalid(String field) {
        return cn.jualn.miniapp.common.exception.ContractProblemException.validation(new cn.jualn.miniapp.common.exception.ContractProblemException.Violation("query", "#/" + field, "INVALID_VALUE", "Invalid query value"));
    }
}
