package cn.jualn.miniapp.module.audit.service.history;

import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.audit.entity.ContentAuditLog;
import cn.jualn.miniapp.module.audit.mapper.ContentAuditLogMapper;
import cn.jualn.miniapp.module.audit.model.AuditScene;
import cn.jualn.miniapp.module.audit.model.AuditSource;
import cn.jualn.miniapp.module.audit.model.AuditStatus;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Private evidence joins its material owner's reservation; the caller submits outside that transaction. */
@Service
@RequiredArgsConstructor
public class PrivateMaterialAudits {
    private final ContentAuditLogMapper logs;

    /** Joins the private file reservation transaction; never submits remote work. */
    @Transactional(propagation = Propagation.MANDATORY)
    public long reservePrivateMaterial(long uploaderId) {
        return reservePrivateMaterial(uploaderId,AuditScene.POINTS_MATERIAL);
    }
    @Transactional(propagation=Propagation.MANDATORY)
    public long reservePrivateMaterial(long uploaderId,AuditScene scene) {
        if(scene!=AuditScene.POINTS_MATERIAL && scene!=AuditScene.LEARNING_TASK_MATERIAL) throw new IllegalArgumentException("Private material scene required");
        var log = ContentAuditLog.builder().targetType(scene.getCode())
                .targetId(uploaderId).auditSource(AuditSource.WX_AUTO.getCode())
                .finalResult(AuditStatus.PENDING.getCode())
                .createdAt(LocalDateTime.now(TimeConfig.BUSINESS_ZONE)).build();
        if (logs.insert(log) != 1 || log.getId() == null)
            throw new IllegalStateException("Private material audit reservation failed");
        return log.getId();
    }

    /** Null denotes absent, mismatched or unacknowledged evidence, never a passed check. */
    public Integer privateMaterialResult(long uploaderId, long auditId) {
        return privateMaterialResult(uploaderId,auditId,AuditScene.POINTS_MATERIAL);
    }
    public Integer privateMaterialResult(long uploaderId,long auditId,AuditScene scene) {
        var result = logs.selectById(auditId);
        if (result == null || !Long.valueOf(uploaderId).equals(result.getTargetId())
                || !Integer.valueOf(scene.getCode()).equals(result.getTargetType())
                || !Integer.valueOf(AuditSource.WX_AUTO.getCode()).equals(result.getAuditSource())
                || result.getWxTraceId() == null || result.getWxTraceId().isBlank()) return null;
        return result.getFinalResult();
    }
}
