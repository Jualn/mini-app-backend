package cn.jualn.miniapp.module.authorization.service;
import lombok.Data;
import java.util.List;
import java.time.LocalDateTime;
import static cn.jualn.miniapp.module.authorization.model.RbacModels.*;
/** Read-only historical shapes and encoding shared with formal ROOT audit persistence. */
final class RbacHistoricalEvidence {
    private RbacHistoricalEvidence() {}
    public record State(Subject subject, List<Assignment> assignments) {
    }

    public record Effect(String id, long userId, String assignmentId, State before, State after) {
    }

    public record StoredEffect(String id, long userId, String assignmentId, String beforeSnapshot, String afterSnapshot) {}
    @Data
    public static class StoredOperation {
        private String id, environmentId, kind, executorRef, approvalRef, approvalSha256;
        private String requestFingerprint, requestJson, approvalsJson, receipt;
        private Integer snapshotVersion;
        private LocalDateTime occurredAt;
    }


    static String encode(Object value) {
        try { return RbacJson.mapper().writeValueAsString(value); }
        catch (java.io.IOException e) { throw new IllegalStateException("Cannot encode ROOT evidence",e); }
    }
    static String fingerprint(Object value) { return RbacCatalog.hash(encode(value).getBytes(java.nio.charset.StandardCharsets.UTF_8)); }
}
