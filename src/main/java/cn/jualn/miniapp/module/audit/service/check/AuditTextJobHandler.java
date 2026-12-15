package cn.jualn.miniapp.module.audit.service.check;

import cn.jualn.miniapp.infrastructure.async.job.JobHandler;
import cn.jualn.miniapp.infrastructure.async.job.UnknownOutcomeException;
import cn.jualn.miniapp.module.audit.service.safety.ContentSafetyCheckExecution;
import cn.jualn.miniapp.module.audit.service.safety.ContentSafetyReviewService;
import cn.jualn.miniapp.module.user.service.UserWechatIdentityService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AuditTextJobHandler implements JobHandler<AuditTextJobPayload> {
    private final WechatAuditChecks auditService;
    private final UserWechatIdentityService userService;
    @org.springframework.beans.factory.annotation.Autowired
    private ContentSafetyCheckExecution execution;

    @Override public String jobType() { return "audit.text.submit"; }
    @Override public int schemaVersion() { return 1; }
    @Override public Class<AuditTextJobPayload> payloadType() { return AuditTextJobPayload.class; }

    @Override
    public void handle(AuditTextJobPayload payload) {
        long logId=execution==null?payload.auditLogId():execution.prepare(payload.auditLogId());
        if(logId==0) return;
        String openid;
        try {openid=payload.actorUserId()==null?null:userService.getMiniOpenid(payload.actorUserId());}
        catch(RuntimeException failure) {if(execution!=null) execution.failedBeforeInvocation(logId);throw failure;}
        try { auditService.doTextCheck(CheckTextCommand.builder()
                .auditLogId(logId).auditScene(payload.auditScene()).targetId(payload.targetId())
                .content(payload.content()).scene(payload.scene())
                .openid(openid)
                .build());
        } catch(RuntimeException failure) {
            if(!ContentSafetyReviewService.supported(payload.auditScene())) throw failure;
            if(execution!=null) execution.unknown(logId);
            throw new UnknownOutcomeException("Text check outcome requires reconciliation",failure);
        }
    }
}
