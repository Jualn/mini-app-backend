package cn.jualn.miniapp.module.authorization.mapper;

import java.time.LocalDateTime;
import lombok.Data;

/** Stored delegation authority; its field shape is also used by historical evidence and cursor binding. */
@Data
public class AuthorityRow {
    private String id;
    private long granteeUserId;
    private long grantedBy;
    private String rootAssignmentId;
    private String ceilings;
    private String memberBindings;
    private String recipientRule;
    private LocalDateTime grantedAt;
    private LocalDateTime expiresAt;
    private String reason;
    private long revision;
    private LocalDateTime revokedAt;
    private Long revokedBy;
    private String revocationReason;
    private String changeId;
}
