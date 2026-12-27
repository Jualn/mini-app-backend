package cn.jualn.miniapp.module.learningtask.web.assignment;

import cn.jualn.miniapp.module.learningtask.model.AssignmentContext;
import cn.jualn.miniapp.module.learningtask.model.AssignmentProgress;
import cn.jualn.miniapp.module.learningtask.model.LearningTaskEtags;
import cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAction;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAuthority;
import cn.jualn.miniapp.module.learningtask.service.assignment.LearningAssignmentQueries;
import cn.jualn.miniapp.module.learningtask.service.assignment.LearningAssignmentReads;
import cn.jualn.miniapp.module.learningtask.service.assignment.LearningTaskAssignments;
import cn.jualn.miniapp.module.learningtask.service.assignment.RevokeAssignmentCommand;
import cn.jualn.miniapp.module.learningtask.service.audience.LearningTaskRecipientDisplays;
import cn.jualn.miniapp.module.learningtask.web.TaskHttpValues;
import cn.jualn.miniapp.module.learningtask.web.publication.TaskLifecycleRequest;
import jakarta.servlet.http.HttpServletRequest;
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
public class LearningAssignmentController {
    private final LearningAssignmentReads tasks;
    private final LearningTaskAssignments changes;
    private final LearningAssignmentQueries queries;
    private final TaskAuthority authority;
    private final LearningAssignmentConverter converter;
    private final LearningTaskRecipientDisplays recipientDisplays;

    @ModelAttribute
    public void authorizeEntry(HttpServletRequest request) {
        String path = request.getRequestURI();
        TaskAction action;
        if (!path.contains("/v1/admin/")) {
            action = path.endsWith(":confirm") ? TaskAction.CONFIRM : TaskAction.MY_READ;
        } else if (path.endsWith(":revoke")) {
            action = TaskAction.REVOKE;
        } else if (path.matches(".*/assignments/[^/]+")) {
            action = TaskAction.ASSIGNMENT_READ;
        } else {
            action = TaskAction.READ;
        }
        this.authority.authorize(action, null, null);
    }

    @GetMapping("/v1/users/me/learning-tasks")
    public ResponseEntity<MyAssignmentPageResponse> mine(@RequestParam(required = false) String cursor, @RequestParam(defaultValue = "20") String pageSize,
                                                           @RequestParam(required = false) String progress) {
        checkProgress(progress);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(converter.mine(queries.mine(cursor, number(pageSize, 50), progress)));
    }

    @GetMapping("/v1/users/me/learning-task-assignments/{assignmentId}")
    public ResponseEntity<MyAssignmentResponse> detail(@PathVariable String assignmentId) {
        long assignment = TaskHttpValues.taskId(assignmentId), task = queries.ownTask(assignment);
        return mineResponse(tasks.mine(task, assignment));
    }

    @PostMapping("/v1/users/me/learning-task-assignments/{assignmentId}:confirm")
    public ResponseEntity<MyAssignmentResponse> confirm(@PathVariable String assignmentId, @RequestBody ConfirmAssignmentRequest request,
                                                                @RequestHeader(value = "If-Match", required = false) String tag, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        long assignment = TaskHttpValues.taskId(assignmentId), task = queries.ownTask(assignment);
        var result = changes.confirm(task, assignment, tag, key);
        return mineResponse(result);
    }

    @GetMapping("/v1/admin/learning-tasks/{taskId}/assignments")
    public ResponseEntity<AssignmentPageResponse> assignments(@PathVariable String taskId,
                                                                          @RequestParam(defaultValue = "1") String page, @RequestParam(defaultValue = "20") String pageSize,
                                                                          @RequestParam(required = false) String allocationStatus, @RequestParam(required = false) String progress, @RequestParam(required = false) String userId,
                                                                          @RequestParam(required = false) String q) {
        checkProgress(progress);
        if (allocationStatus != null && !java.util.Set.of("ACTIVE", "REVOKED").contains(allocationStatus)) {
            throw invalid("allocationStatus");
        }
        if (q != null && (q.isBlank() || q.codePointCount(0,q.length()) > 100)) throw invalid("q");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(converter.assignments(queries.assignments(TaskHttpValues.taskId(taskId), number(page, Integer.MAX_VALUE),
                number(pageSize, 100), allocationStatus, progress, userId == null ? null : TaskHttpValues.taskId(userId), q == null ? null : q.strip())));
    }

    @GetMapping("/v1/admin/learning-tasks/{taskId}/assignments/{assignmentId}")
    public ResponseEntity<AssignmentResponse> assignment(@PathVariable String taskId, @PathVariable String assignmentId) {
        long task = TaskHttpValues.taskId(taskId);
        var result = tasks.adminAssignment(task, TaskHttpValues.taskId(assignmentId));
        long actor = this.authority.authorize(TaskAction.ASSIGNMENT_READ, task, null);
        var displays = recipientDisplays.assignments(actor, task, java.util.List.of(result.assignment().subject()));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .eTag(LearningTaskEtags.assignment(result.task(), result.assignment()))
                .body(converter.assignment(result.assignment(), displays.get(result.assignment().subject().key())));
    }

    @GetMapping("/v1/admin/learning-tasks/{taskId}/statistics")
    public ResponseEntity<TaskStatisticsResponse> statistics(@PathVariable String taskId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(converter.statistics(queries.statistics(TaskHttpValues.taskId(taskId))));
    }

    @PostMapping("/v1/admin/learning-tasks/{taskId}/assignments/{assignmentId}:revoke")
    public ResponseEntity<AssignmentResponse> revoke(@PathVariable String taskId, @PathVariable String assignmentId, @RequestBody TaskLifecycleRequest request,
                                                                 @RequestHeader(value = "If-Match", required = false) String tag, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        if (request.firstDeadline() != null) {
            throw LearningTaskProblems.invalid("body");
        }
        var result = changes.revoke(TaskHttpValues.taskId(taskId), TaskHttpValues.taskId(assignmentId), new RevokeAssignmentCommand(request.reason()), tag, key);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).eTag(LearningTaskEtags.assignment(result.task(), result.assignment())).body(converter.assignment(result.assignment()));
    }

    private ResponseEntity<MyAssignmentResponse> mineResponse(AssignmentContext result) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .eTag(LearningTaskEtags.assignment(result.task(), result.assignment()))
                .body(converter.mine(result));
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

    private void checkProgress(String value) {
        if (value != null) {
            try {
                AssignmentProgress.valueOf(value);
            } catch (IllegalArgumentException failure) {
                throw invalid("progress");
            }
        }
    }

    private cn.jualn.miniapp.common.exception.ContractProblemException invalid(String field) {
        return cn.jualn.miniapp.common.exception.ContractProblemException.validation(new cn.jualn.miniapp.common.exception.ContractProblemException.Violation("query", "#/" + field, "INVALID_VALUE", "Invalid query value"));
    }
}
