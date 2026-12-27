package cn.jualn.miniapp.module.learningtask.web.submission;

import cn.jualn.miniapp.module.learningtask.web.submission.LearningTaskFileRequest.*;

import cn.jualn.miniapp.module.learningtask.service.submission.LearningTaskFiles;
import cn.jualn.miniapp.module.learningtask.web.LearningTaskCounterSerializer;
import cn.jualn.miniapp.module.learningtask.web.TaskHttpValues;
import cn.jualn.miniapp.module.media.service.learning.LearningMaterialService;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class LearningTaskFileController {
    private final LearningTaskFiles files;

    @ModelAttribute
    public void entry(HttpServletRequest request) {
        String uri = request.getRequestURI();
        files.entry(uri.startsWith(request.getContextPath() + "/v1/admin/"), uri.endsWith("learning-task-file-capabilities"), "POST".equals(request.getMethod()));
    }

    public record Credentials(String bucket, String region, List<String> objectKeys, String tmpSecretId,
                              String tmpSecretKey, String sessionToken,
                              @JsonSerialize(using = LearningTaskCounterSerializer.class) long expiredTime,
                              String customDomain, String uploadId) {
        @Override
        public String toString() {
            return "LearningTaskFileCredentials[redacted]";
        }
    }

    public record FileCapabilitiesResponse(int maximumFiles, List<String> availableKinds, String asOf) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record FileResponse(String fileId, String assignmentId, String fileName, String kind,
                               String contentType, int sizeBytes, String createdAt, String unboundExpiresAt) {
        static FileResponse from(LearningMaterialService.File file) {
            return new FileResponse(file.fileId(), file.assignmentId(), file.fileName(), file.kind(),
                    file.contentType(), file.sizeBytes(), file.createdAt(), file.unboundExpiresAt());
        }
    }

    public record FileAccessResponse(String url, String expiresAt) {
        @Override public String toString() {
            return "LearningTaskFileAccess[redacted]";
        }

        static FileAccessResponse from(LearningTaskFiles.AccessView view) {
            return new FileAccessResponse(view.url(), view.expiresAt());
        }
    }

    public record AdminFileAccessResponse(String url, String expiresAt, String kind, String contentType, int sizeBytes) {
        @Override public String toString() {
            return "LearningTaskAdminFileAccess[redacted]";
        }

        static AdminFileAccessResponse from(LearningTaskFiles.AccessView view) {
            return new AdminFileAccessResponse(view.url(), view.expiresAt(), view.kind(), view.contentType(), view.sizeBytes());
        }
    }

    @GetMapping("/v1/admin/learning-task-file-capabilities")
    public ResponseEntity<FileCapabilitiesResponse> capabilities(@RequestParam(required = false) String taskId, @RequestParam(required = false) String targetType, @RequestParam(required = false) String organizationId) {
        var capabilities = files.capabilities(taskId == null ? null : TaskHttpValues.taskId(taskId), targetType, organizationId);
        return ok(new FileCapabilitiesResponse(capabilities.maximumFiles(), capabilities.availableKinds(), capabilities.asOf()));
    }

    @PostMapping("/v1/users/me/learning-task-assignments/{assignmentId}/file-upload-credentials")
    public ResponseEntity<Credentials> upload(@PathVariable String assignmentId, @RequestBody Upload body, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var c = files.upload(TaskHttpValues.taskId(assignmentId), body.files(), key);
        return ok(new Credentials(c.bucket(), c.region(), c.objectKeys(), c.tmpSecretId(), c.tmpSecretKey(), c.sessionToken(), c.expiredTime(), c.customDomain(), c.uploadId()));
    }

    @PostMapping("/v1/users/me/learning-task-assignments/{assignmentId}/files")
    public ResponseEntity<FileResponse> register(@PathVariable String assignmentId, @RequestBody Register body, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var result = files.register(TaskHttpValues.taskId(assignmentId), body.uploadId(), body.fileIndex(), key);
        return ResponseEntity.created(URI.create("/v1/users/me/learning-task-assignments/" + assignmentId + "/files/" + result.fileId())).cacheControl(CacheControl.noStore()).body(FileResponse.from(result));
    }

    @GetMapping("/v1/users/me/learning-task-assignments/{assignmentId}/files/{fileId}")
    public ResponseEntity<FileResponse> metadata(@PathVariable String assignmentId, @PathVariable String fileId) {
        return ok(FileResponse.from(files.metadata(TaskHttpValues.taskId(assignmentId), TaskHttpValues.taskId(fileId))));
    }

    @GetMapping("/v1/users/me/learning-task-assignments/{assignmentId}/files/{fileId}/access")
    public ResponseEntity<FileAccessResponse> access(@PathVariable String assignmentId, @PathVariable String fileId) {
        return ok(FileAccessResponse.from(files.access(TaskHttpValues.taskId(assignmentId), TaskHttpValues.taskId(fileId), false)));
    }

    @GetMapping("/v1/admin/learning-task-files/{fileId}/access")
    public ResponseEntity<AdminFileAccessResponse> adminAccess(@PathVariable String fileId) {
        return ok(AdminFileAccessResponse.from(files.access(null, TaskHttpValues.taskId(fileId), true)));
    }

    private <T> ResponseEntity<T> ok(T value) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(value);
    }
}
