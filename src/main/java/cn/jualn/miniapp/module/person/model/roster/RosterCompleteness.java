package cn.jualn.miniapp.module.person.model.roster;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;

/** Evidence for the entire organization roster, not the completeness of one person's memberships. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record RosterCompleteness(String organizationId, String status, String verification, String membershipVersion,
                                 String version, Instant evaluatedAt, String confirmedMembershipVersion,
                                 String confirmedByUserId, Instant confirmedAt, String verificationReference,
                                 String lastChangeId) {
    public record RosterChange(String action, String membershipVersion, String reason, String verificationReference) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RosterEvent(String changeId, String organizationId, String action, Instant recordedAt,
                              String membershipVersion, String operatorUserId, String reason, String verificationReference) {}
}
