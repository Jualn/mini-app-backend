package cn.jualn.miniapp.module.person.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalDateTime;
import java.util.List;

/** Person fact scope. Distinct from the assignment-backed business scope used as Duty evidence. */
public record PersonScopeGrant(String scopeGrantId, String granteeUserId, String mode, Target target, ActionSet actionSet,
                               String status, LocalDateTime validFrom, LocalDateTime validUntil, String grantedByUserId,
                               String reason, String verificationReference, String source, String authorityGrantId,
                               String version, LocalDateTime revokedAt, String revokedByUserId, String revokeReason) {
    public enum Domain { IDENTITY, ORGANIZATION, POINTS }
    public enum Action { READ, MAINTAIN, REVIEW, REVERSE }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Target(String type, String personId, String organizationId) {}

    public record ActionSet(Domain domain, List<Action> actions) {
        public ActionSet { actions = List.copyOf(actions); }
    }

    public record ScopeChange(String granteeUserId, Target target, ActionSet actionSet, LocalDateTime validUntil,
                              String reason, String verificationReference) {}
    public record Reason(String reason, String verificationReference) {}
}
