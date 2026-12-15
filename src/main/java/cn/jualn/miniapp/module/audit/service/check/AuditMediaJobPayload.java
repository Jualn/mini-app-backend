package cn.jualn.miniapp.module.audit.service.check;

import cn.jualn.miniapp.module.audit.model.AuditScene;
import cn.jualn.miniapp.module.media.enums.MediaType;

public record AuditMediaJobPayload(long auditLogId, AuditScene auditScene, long targetId,
                                   String mediaUrl, MediaType mediaType, int scene, Long actorUserId) {
}
