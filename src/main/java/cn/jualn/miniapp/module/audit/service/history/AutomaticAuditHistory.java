package cn.jualn.miniapp.module.audit.service.history;

import cn.jualn.miniapp.module.audit.entity.ContentAuditLog;
import cn.jualn.miniapp.module.audit.mapper.ContentAuditLogMapper;
import cn.jualn.miniapp.module.audit.model.AuditScene;
import cn.jualn.miniapp.module.audit.model.AuditStatus;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Owns legacy automatic audit evidence, distinct from immutable content-safety review rounds. */
@Service
@RequiredArgsConstructor
public class AutomaticAuditHistory {
    private final ContentAuditLogMapper logs;

    public boolean allPassed(AuditScene scene, long targetId) {
        long total = logs.selectCount(subject(scene, targetId));
        if (total <= 0 || logs.selectCount(subject(scene, targetId)
                .eq(ContentAuditLog::getFinalResult, AuditStatus.REJECT.getCode())) > 0) return false;
        return logs.selectCount(subject(scene, targetId)
                .eq(ContentAuditLog::getFinalResult, AuditStatus.PASS.getCode())) >= total;
    }

    private LambdaQueryWrapper<ContentAuditLog> subject(AuditScene scene, long targetId) {
        return new LambdaQueryWrapper<ContentAuditLog>().eq(ContentAuditLog::getTargetId, targetId)
                .eq(ContentAuditLog::getTargetType, scene.getCode());
    }
}
