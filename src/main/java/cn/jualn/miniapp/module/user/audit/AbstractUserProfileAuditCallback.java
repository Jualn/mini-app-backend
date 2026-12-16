package cn.jualn.miniapp.module.user.audit;

import cn.jualn.miniapp.module.audit.api.AuditResultCallback;

/** Late results are retained by Audit, never used to publish, revert or notify a profile. */
public abstract class AbstractUserProfileAuditCallback implements AuditResultCallback {
    @Override
    public final void onPass(Long userId, Long auditLogId) {
        // An old approval cannot replace the current effective profile.
    }

    @Override
    public final void onReject(Long userId, Long auditLogId, String reason) {
        // Replayed rejections cannot clear a newer profile or send a second notification.
    }
}
