package cn.jualn.miniapp.module.audit.service.completion;

import cn.jualn.miniapp.infrastructure.async.outbox.OutboxService;
import cn.jualn.miniapp.module.audit.entity.ContentAuditLog;
import cn.jualn.miniapp.module.audit.mapper.ContentAuditLogMapper;
import cn.jualn.miniapp.module.audit.model.AuditScene;
import cn.jualn.miniapp.module.audit.model.AuditStatus;
import cn.jualn.miniapp.module.audit.service.safety.ContentSafetyReviewService;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.RequiredArgsConstructor;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AuditResultPersistenceService {
    private static final int WX_RESULT_NORMAL = 0;
    private static final int WX_RESULT_RISK = 1;
    private enum Check { TEXT, MEDIA }

    private final ContentAuditLogMapper auditLogMapper;
    private final OutboxService outboxService;
    @org.springframework.beans.factory.annotation.Autowired
    private ContentSafetyReviewService reviews;

    @Transactional(rollbackFor = Exception.class)
    public boolean completeText(long auditLogId, AuditScene scene, long targetId, String wxTraceId,
                                AuditStatus result, String wxDetail, String reason) {
        return updateAndAppend(Check.TEXT, auditLogId, scene, targetId, wxTraceId, result, wxDetail, reason);
    }

    @Transactional(rollbackFor = Exception.class)
    public boolean completeMedia(long auditLogId, AuditScene scene, long targetId, String wxTraceId,
                                 AuditStatus result, String wxDetail, String reason) {
        return updateAndAppend(Check.MEDIA, auditLogId, scene, targetId, wxTraceId, result, wxDetail, reason);
    }

    private LambdaUpdateWrapper<ContentAuditLog> textCondition(long auditLogId, AuditScene scene, long targetId) {
        return new LambdaUpdateWrapper<ContentAuditLog>()
                .eq(ContentAuditLog::getId, auditLogId)
                .eq(ContentAuditLog::getTargetType, scene.getCode())
                .eq(ContentAuditLog::getTargetId, targetId)
                .eq(ContentAuditLog::getFinalResult, AuditStatus.PENDING.getCode());
    }

    private boolean updateAndAppend(Check check, long auditLogId,
                                    AuditScene scene, long targetId, String wxTraceId,
                                    AuditStatus result, String wxDetail, String reason) {
        boolean versioned = reviews != null && reviews.forCheck(auditLogId) != null;
        var observation = versioned ? cn.jualn.miniapp.module.audit.service.safety.ContentSafetyResults.interpret(new com.fasterxml.jackson.databind.ObjectMapper(),wxDetail) : null;
        var update = ContentAuditLog.builder()
                .wxTraceId(wxTraceId)
                .wxResult(result == AuditStatus.PASS ? WX_RESULT_NORMAL : WX_RESULT_RISK)
                .wxDetail(wxDetail)
                .finalResult(versioned && "unknown".equals(observation.result()) ? AuditStatus.PENDING.getCode() : result.getCode());
        int affected = switch (check) {
            case TEXT -> auditLogMapper.update(update.build(), textCondition(auditLogId, scene, targetId));
            case MEDIA -> auditLogMapper.completeWechatMedia(update.id(auditLogId)
                    .targetType(scene.getCode()).targetId(targetId).build());
        };
        if (affected != 1) {
            return false;
        }
        if (versioned) reviews.observe(auditLogId,wxDetail);
        outboxService.append("audit.completed", 1, MDC.get("operationId"), "audit-log",
                String.valueOf(auditLogId),
                new AuditCompletedEventPayload(auditLogId, scene, targetId,
                        result == AuditStatus.PASS, reason));
        return true;
    }
}
