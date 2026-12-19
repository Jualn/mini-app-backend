package cn.jualn.miniapp.module.person.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalDateTime;

/** personId 标识独立的人员主体，不代表登录账号或授权主体。 */
public final class PersonProfiles {
    private PersonProfiles() {}

    public record Create(String realName, String majorClass, String reason, String verificationReference) {
    }

    public record NameChange(String realName, String reason, String verificationReference) {
    }

    public record Lifecycle(String action, String reason, String verificationReference) {
    }

    public record MajorClassPatch(boolean present, String majorClass, String reason, String verificationReference) {
    }

    public record Profile(String personId, String realName, String status, String version,
                          LocalDateTime createdAt, LocalDateTime updatedAt, String lastChangeId) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Provenance(String sourceKind, String sourceReference, String confirmedByUserId,
                             LocalDateTime confirmedAt) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Registration(String personId, String majorClass, String lastAction, Provenance provenance,
                               String version) {
    }
}
