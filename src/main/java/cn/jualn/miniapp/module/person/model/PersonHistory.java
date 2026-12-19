package cn.jualn.miniapp.module.person.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalDateTime;
import java.util.List;

public final class PersonHistory {
    private PersonHistory() {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Audit(String changeId, String personId, String operation, String operatorUserId,
                        LocalDateTime recordedAt, String reason, String verificationReference,
                        String aggregateKind, String resourceId, String beforeVersion, String afterVersion) {
    }

    public record AuditPage(List<Audit> items, int page, int pageSize, long totalItems, LocalDateTime evaluatedAt) {
    }
}
