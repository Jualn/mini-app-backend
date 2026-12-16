package cn.jualn.miniapp.module.audit.service.check;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.infrastructure.async.job.JobHandler;
import cn.jualn.miniapp.infrastructure.async.job.UnknownOutcomeException;
import cn.jualn.miniapp.module.audit.api.CheckMediaCommand;
import cn.jualn.miniapp.module.audit.api.MediaAuditChecks;
import cn.jualn.miniapp.module.audit.service.safety.ContentSafetyCheckExecution;
import cn.jualn.miniapp.module.media.service.delivery.MediaDeliveryUrls;
import cn.jualn.miniapp.module.media.service.delivery.MediaSafetySource;
import cn.jualn.miniapp.module.user.service.identity.MiniProgramIdentity;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClientException;

@Component
@RequiredArgsConstructor
public class AuditMediaJobHandler implements JobHandler<AuditMediaJobPayload> {
    private final MediaAuditChecks auditService;
    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.beans.factory.ObjectProvider<MediaSafetySource> mediaSources;
    private final MiniProgramIdentity userService;
    @org.springframework.beans.factory.annotation.Autowired
    private ContentSafetyCheckExecution execution;

    @Override public String jobType() { return "audit.media.submit"; }
    @Override public int schemaVersion() { return 1; }
    @Override public Class<AuditMediaJobPayload> payloadType() { return AuditMediaJobPayload.class; }

    @Override
    public void handle(AuditMediaJobPayload payload) {
        long logId=execution==null?payload.auditLogId():execution.prepare(payload.auditLogId());
        if(logId==0) return;
        String openid;
        try {openid=payload.actorUserId()==null?null:userService.getMiniOpenid(payload.actorUserId());}
        catch(RuntimeException failure) {if(execution!=null) execution.failedBeforeInvocation(logId);throw failure;}
        String providerUrl;
        try {providerUrl=payload.mediaUrl()!=null && payload.mediaUrl().contains(MediaDeliveryUrls.PATH)
                ?mediaSources.getObject().resolve(payload.mediaUrl()):payload.mediaUrl();}
        catch(RuntimeException beforeInvocation){if(execution!=null)execution.failedBeforeInvocation(logId);throw beforeInvocation;}
        try {
            auditService.doMediaCheck(CheckMediaCommand.builder()
                    .auditLogId(logId).auditScene(payload.auditScene()).targetId(payload.targetId())
                    .mediaUrl(providerUrl).mediaType(payload.mediaType()).scene(payload.scene())
                    .openid(openid)
                    .build());
        } catch (ContractProblemException | WebClientException | UnknownOutcomeException uncertain) {
            var unknown = uncertain instanceof UnknownOutcomeException existing
                    ? existing : new UnknownOutcomeException("Media audit submission outcome is unknown", uncertain);
            try {
                if (execution != null) execution.unknown(logId);
            } catch (RuntimeException recordFailure) {
                // A second database failure must not turn a remote unknown into a retryable submission.
                unknown.addSuppressed(recordFailure);
            }
            throw unknown;
        }
    }
}
