package cn.jualn.miniapp.module.audit.service.completion;

import cn.jualn.miniapp.module.audit.model.AuditScene;

public record AuditCompletedEventPayload(long auditLogId, AuditScene auditScene, long targetId,
                                         boolean passed, String reason) {
}
