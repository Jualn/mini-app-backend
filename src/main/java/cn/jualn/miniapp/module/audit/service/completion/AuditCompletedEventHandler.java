package cn.jualn.miniapp.module.audit.service.completion;

import cn.jualn.miniapp.infrastructure.async.message.EventConsumptionService;
import cn.jualn.miniapp.infrastructure.async.message.EventHandler;
import cn.jualn.miniapp.infrastructure.async.message.MessageEnvelope;
import cn.jualn.miniapp.module.audit.api.AuditResultCallback;
import cn.jualn.miniapp.module.audit.model.AuditScene;
import cn.jualn.miniapp.module.audit.service.safety.ContentSafetyReviewService;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class AuditCompletedEventHandler implements EventHandler<AuditCompletedEventPayload> {
    private final Map<AuditScene, AuditResultCallback> registry;
    private final EventConsumptionService consumptionService;
    @org.springframework.beans.factory.annotation.Autowired
    private ContentSafetyReviewService reviews;

    @Override public String topic() { return "audit.completed"; }
    @Override public int schemaVersion() { return 1; }
    @Override public Class<AuditCompletedEventPayload> payloadType() { return AuditCompletedEventPayload.class; }

    @Override
    @Transactional(rollbackFor = Exception.class, isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public void handle(AuditCompletedEventPayload payload, MessageEnvelope envelope) {
        if (!consumptionService.beginOnce("audit-completed-v1", envelope.messageId())) return;
        if (ContentSafetyReviewService.supported(payload.auditScene())) {
            reviews.reconcile(payload.auditLogId());
            return;
        }
        AuditResultCallback callback = registry.get(payload.auditScene());
        if (callback == null) {
            throw new IllegalArgumentException("No audit callback for scene " + payload.auditScene());
        }
        if (payload.passed()) {
            callback.onPass(payload.targetId(), payload.auditLogId());
        } else {
            callback.onReject(payload.targetId(), payload.auditLogId(), payload.reason());
        }
    }
}
