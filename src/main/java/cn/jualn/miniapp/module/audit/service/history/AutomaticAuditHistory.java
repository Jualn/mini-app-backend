package cn.jualn.miniapp.module.audit.service.history;

import cn.jualn.miniapp.module.audit.mapper.ContentAuditLogMapper;
import cn.jualn.miniapp.module.audit.model.AuditScene;
import cn.jualn.miniapp.module.audit.model.AuditStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Owns legacy automatic audit evidence, distinct from immutable content-safety review rounds. */
@Service
@RequiredArgsConstructor
public class AutomaticAuditHistory {
    private final ContentAuditLogMapper logs;

    public boolean allPassed(AuditScene scene, long targetId) {
        return logs.allPassed(scene.getCode(), targetId, AuditStatus.PASS.getCode());
    }
}
