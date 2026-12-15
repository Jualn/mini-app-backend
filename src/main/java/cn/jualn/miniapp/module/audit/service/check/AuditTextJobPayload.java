package cn.jualn.miniapp.module.audit.service.check;

import cn.jualn.miniapp.module.audit.model.AuditScene;

public record AuditTextJobPayload(long auditLogId, AuditScene auditScene, long targetId,
                                  String content, int scene, Long actorUserId) {
}
