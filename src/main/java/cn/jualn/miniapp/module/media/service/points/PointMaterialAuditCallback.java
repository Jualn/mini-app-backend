package cn.jualn.miniapp.module.media.service.points;

import cn.jualn.miniapp.module.audit.api.AuditTarget;
import cn.jualn.miniapp.module.audit.model.AuditScene;
import cn.jualn.miniapp.module.audit.api.AuditResultCallback;
import org.springframework.stereotype.Component;

/** The callback stores evidence only; a subsequent authorized register command owns registration. */
@Component
@AuditTarget(AuditScene.POINTS_MATERIAL)
public class PointMaterialAuditCallback implements AuditResultCallback {
    @Override public void onPass(Long targetId, Long auditLogId) { }
    @Override public void onReject(Long targetId, Long auditLogId, String reason) { }
}
