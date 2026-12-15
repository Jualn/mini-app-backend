package cn.jualn.miniapp.module.media.service.learning;

import cn.jualn.miniapp.module.audit.api.AuditTarget;
import cn.jualn.miniapp.module.audit.model.AuditScene;
import cn.jualn.miniapp.module.audit.api.AuditResultCallback;
import org.springframework.stereotype.Component;
@Component @AuditTarget(AuditScene.LEARNING_TASK_MATERIAL)
public class LearningMaterialAuditCallback implements AuditResultCallback {
    @Override public void onPass(Long targetId,Long auditLogId) {}
    @Override public void onReject(Long targetId,Long auditLogId,String reason) {}
}
