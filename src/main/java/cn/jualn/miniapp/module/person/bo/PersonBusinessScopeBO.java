package cn.jualn.miniapp.module.person.bo;
import java.time.LocalDateTime;
import java.util.List;
/** Immutable business scope, membership and delivery facts. No service or mapper dependency. */
public final class PersonBusinessScopeBO {
 private PersonBusinessScopeBO() {}
    public record Scope(String id, long granteeUserId, String dutyCode, String assignmentId, String authorityId,
                        String rootAssignmentId,
                        String selection, String memberBindings, long grantedBy, LocalDateTime grantedAt,
                        LocalDateTime expiresAt, String changeId,
                        LocalDateTime revokedAt, Long revokedBy, String revocationReason) {
    }
    public record Roster(String verification, String version, String membershipDigest, String sourceReference) {
    }
    public record MemberRef(String personId, String membershipId) {
    }
    public record HistoricalMemberOption(String personId, String displayName, String majorClass) {
    }
    public record DeliveryBinding(String status, Long userId, String bindingId) {
    }
    public record AccountBinding(String personId, String bindingId) {
    }
    public record Lifecycle(String status) {
    }
    public record OrganizationFact(String organizationId, String name, String status) {
    }
    public record MemberBinding(String personId, String bindingId, String membershipId) {
    }
}
