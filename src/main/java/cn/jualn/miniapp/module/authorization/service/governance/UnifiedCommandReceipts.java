package cn.jualn.miniapp.module.authorization.service.governance;

import cn.jualn.miniapp.module.authorization.service.catalog.RbacCatalog;
import cn.jualn.miniapp.module.authorization.service.duty.UnifiedDutyReader;

import cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal;
import cn.jualn.miniapp.module.authorization.mapper.CommandRow;
import cn.jualn.miniapp.module.authorization.mapper.UnifiedMapper;
import org.springframework.http.HttpStatus;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;

import static cn.jualn.miniapp.module.authorization.support.UnifiedProblems.problem;
import static cn.jualn.miniapp.module.authorization.support.UnifiedProblems.unavailable;

/** Durable command/idempotency evidence written in the governance owner's existing transaction. */
record UnifiedCommandReceipts(UnifiedMapper mapper, UnifiedDutyReader reader, AdminAuditJournal managementAudit) {
    <T> T replay(long actor, String op, String target, String key, Object request, Class<T> type) {
        var c = mapper.command(actor, op, target, key);
        if (c == null) return null;
        if (!fingerprint(request).equals(c.getFingerprint()))
            throw problem(HttpStatus.CONFLICT, "unified-idempotency-conflict");
        return reader.decode(c.getResultJson(), type);
    }

    void save(String id, long actor, String op, String target, String key, Object request, Object result, Object audit, LocalDateTime now) {
        var c = new CommandRow();
        c.setId(id);
        c.setActor(actor);
        c.setOperation(op);
        c.setTarget(target);
        c.setCommandKey(key);
        c.setFingerprint(fingerprint(request));
        c.setRequestJson(reader.encode(request));
        c.setResultJson(reader.encode(result));
        c.setAuditJson(reader.encode(audit));
        c.setOccurredAt(now);
        if (mapper.insertCommand(c) != 1) throw unavailable();
        if (!"previewDutyChange".equals(op)) managementAudit.operation(id, actor, op, "AUTHORIZATION", target, now);
    }

    String fingerprint(Object value) {
        return fingerprint(reader, value);
    }

    static String fingerprint(UnifiedDutyReader reader, Object value) {
        return RbacCatalog.hash(reader.encode(value).getBytes(StandardCharsets.UTF_8));
    }

}
