package cn.jualn.miniapp.module.learningtask.web.draft;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.learningtask.entity.LearningTask;
import cn.jualn.miniapp.module.learningtask.model.LearningTaskEtags;
import cn.jualn.miniapp.module.learningtask.model.TaskStatus;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAction;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAuthority;
import cn.jualn.miniapp.module.learningtask.service.draft.AdminTaskQuery;
import cn.jualn.miniapp.module.learningtask.service.draft.LearningTaskDrafts;
import cn.jualn.miniapp.module.learningtask.service.draft.LearningTaskQueries;
import cn.jualn.miniapp.module.learningtask.web.TaskHttpValues;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * B2-A wire adapter; success requires current released grants and all applicable providers.
 */
@RestController
@RequestMapping(value = "/v1/admin/learning-tasks", produces = "application/json")
public class LearningTaskDraftController {
    private final LearningTaskDrafts tasks;
    private final LearningTaskQueries catalog;
    private final TaskAuthority authority;
    private final LearningTaskDraftConverter converter;

    public LearningTaskDraftController(LearningTaskDrafts tasks, LearningTaskQueries catalog, TaskAuthority authority, LearningTaskDraftConverter converter) {
        this.tasks = tasks;
        this.catalog = catalog;
        this.authority = authority;
        this.converter = converter;
    }

    /**
     * Before argument binding; does not replace the service's current resource/scope recheck.
     */
    @ModelAttribute
    public void authorizeEntry(HttpServletRequest request) {
        TaskAction action = switch (request.getMethod()) {
            case "POST" -> TaskAction.CREATE;
            case "PATCH" -> TaskAction.EDIT;
            default -> TaskAction.READ;
        };
        this.authority.authorize(action, null, null);
    }

    @PostMapping(consumes = "application/json")
    public ResponseEntity<AdminTaskResponse> create(@RequestBody LearningTaskDraftRequest.Create request,
                                                             @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var result = tasks.create(converter.create(request), key).task();
        // Fixed mapping of the immutable result: replay preserves original 201, Location, ETag and body.
        return ResponseEntity.created(URI.create("/v1/admin/learning-tasks/" + result.taskId()))
                .cacheControl(CacheControl.noStore()).eTag(LearningTaskEtags.task(result))
                .body(converter.detail(result));
    }

    @GetMapping("/{taskId}")
    public ResponseEntity<AdminTaskResponse> get(@PathVariable String taskId) {
        var result = catalog.get(TaskHttpValues.taskId(taskId));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .eTag(LearningTaskEtags.task(result)).body(converter.detail(result));
    }

    @PatchMapping(value = "/{taskId}", consumes = "application/json")
    public ResponseEntity<AdminTaskResponse> edit(@PathVariable String taskId,
                                                           @RequestBody LearningTaskDraftRequest.Edit request, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        var result = tasks.edit(TaskHttpValues.taskId(taskId), converter.edit(request), ifMatch).task();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .eTag(LearningTaskEtags.task(result)).body(converter.detail(result));
    }

    @GetMapping
    public ResponseEntity<AdminTaskPageResponse> list(@RequestParam(defaultValue = "1") String page,
                                                         @RequestParam(defaultValue = "20") String pageSize, @RequestParam(required = false) String q,
                                                         @RequestParam(required = false) String status) {
        if (q != null && q.codePointCount(0, q.length()) > 200) {
            throw invalidQuery("q");
        }
        TaskStatus lifecycle = null;
        if (status != null) {
            try {
                lifecycle = TaskStatus.valueOf(status);
            } catch (IllegalArgumentException unknown) {
                throw invalidQuery("status");
            }
        }
        var result = catalog.listAdmin(new AdminTaskQuery(integer(page, "page", Integer.MAX_VALUE), integer(pageSize, "pageSize", 100), q, lifecycle));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(converter.page(result));
    }

    private int integer(String value, String field, int max) {
        try {
            int number = Integer.parseInt(value);
            if (number < 1 || number > max) {
                throw invalidQuery(field);
            }
            return number;
        } catch (NumberFormatException invalid) {
            throw invalidQuery(field);
        }
    }

    private ContractProblemException invalidQuery(String field) {
        return ContractProblemException.validation(new ContractProblemException.Violation(
                "query", "#/" + field, "INVALID_VALUE", "Invalid LearningTask query value"));
    }
}
