package cn.jualn.miniapp.module.audit.api;

/**
 * Scene-specific completion effects. AuditConfig registers implementations by
 * {@link AuditTarget}; versioned post/comment rounds reconcile independently.
 */
public interface AuditResultCallback {
    void onPass(Long targetId, Long auditLogId);
    void onReject(Long targetId, Long auditLogId, String reason);
}
