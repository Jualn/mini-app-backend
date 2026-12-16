package cn.jualn.miniapp.module.person.model;

import java.time.LocalDateTime;

/** Identity evidence: UNKNOWN is distinct from a verified absence. Field order is part of fact receipts. */
public record PersonIdentity(String personId, Verification verification, String presence, IdentityRecord currentRecord,
                             String version, String lastChangeId, String verifiedByUserId, LocalDateTime verifiedAt) {
    public record IdentityRecord(String recordId, String identityKind, String stageId, String status,
                                 LocalDateTime validFrom, LocalDateTime validUntil) {}

    public enum ChangeKind { RECORD, TRANSITION, INVALIDATE, REVOKE, CORRECT, VERIFY_NONE, MARK_UNKNOWN, MARK_DISPUTED }

    public record IdentityChange(ChangeKind kind, String stageId, LocalDateTime validUntil, String correctsChangeId,
                                 String reason, String verificationReference) {}
}
