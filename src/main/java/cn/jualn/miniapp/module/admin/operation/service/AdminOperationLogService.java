package cn.jualn.miniapp.module.admin.operation.service;

import cn.jualn.miniapp.module.admin.operation.entity.AdminOperationLog;
import cn.jualn.miniapp.module.admin.operation.mapper.AdminOperationLogMapper;
import lombok.RequiredArgsConstructor;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AdminOperationLogService {

    private final AdminOperationLogMapper adminOperationLogMapper;
    private final AdminAuditJournal managementAudit;

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordOfficialContentStatus(long operatorId,long id,String before,String after) {
        if(adminOperationLogMapper.insert(AdminOperationLog.builder().operatorId(operatorId).action("official-content.status.update")
            .targetType("official-content").targetId(id).reason("Explicit publication state operation")
            .beforeValue(before).afterValue(after).traceId(MDC.get("traceId")).build())!=1) throw new IllegalStateException("Official content audit insert failed");
        managementAudit.operation(java.util.UUID.randomUUID().toString(),operatorId,"PUBLISHED".equals(after)?"publishOfficialContent":"unpublishOfficialContent","OFFICIAL_CONTENT",Long.toString(id),java.time.LocalDateTime.now(java.time.ZoneOffset.UTC));
    }
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordPostDictionaryChange(long operatorId, String kind, long id, String before, String after) {
        adminOperationLogMapper.insert(AdminOperationLog.builder().operatorId(operatorId)
                .action(kind + (before == null ? ".create" : ".update")).targetType(kind).targetId(id)
                .reason("Controlled Post dictionary maintenance")
                .beforeValue(before).afterValue(after).traceId(MDC.get("traceId")).build());
        managementAudit.operation(java.util.UUID.randomUUID().toString(),operatorId,(before==null?"create":"edit")+("post-category".equals(kind)?"PostCategory":"PostTopic"),kind,Long.toString(id),java.time.LocalDateTime.now(java.time.ZoneOffset.UTC));
    }

}
