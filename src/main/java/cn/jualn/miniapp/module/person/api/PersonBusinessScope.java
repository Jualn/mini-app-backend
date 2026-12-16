package cn.jualn.miniapp.module.person.api;

import java.time.LocalDateTime;

/** Duty assignment evidence shared with authorization; preserve the serialized audit field names and order. */
public record PersonBusinessScope(String id, long granteeUserId, String dutyCode, String assignmentId,
                                  String authorityId, String rootAssignmentId, String selection,
                                  String memberBindings, long grantedBy, LocalDateTime grantedAt,
                                  LocalDateTime expiresAt, String changeId, LocalDateTime revokedAt,
                                  Long revokedBy, String revocationReason) {}
