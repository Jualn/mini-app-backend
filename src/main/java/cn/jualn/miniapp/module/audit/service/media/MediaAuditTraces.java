package cn.jualn.miniapp.module.audit.service.media;

import cn.jualn.miniapp.common.constant.RedisKeyConstant;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.audit.mapper.ContentAuditLogMapper;
import cn.jualn.miniapp.module.audit.model.AuditScene;
import cn.jualn.miniapp.module.audit.model.AuditStatus;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** Only the audit log establishes ownership. A cached hint can never select a record to write. */
@Slf4j
@Component
@RequiredArgsConstructor
public class MediaAuditTraces {
    private final ContentAuditLogMapper logs;
    private final RedisService redis;
    private final ObjectMapper json;

    // Preserve the Redis representation of existing in-flight submissions.
    record Binding(Long auditLogId, AuditScene auditScene, Long targetId) {
        boolean complete() {
            return auditLogId != null && auditScene != null && targetId != null;
        }
    }

    /** A single exact, automatic database candidate, including terminal redeliveries. */
    record Match(Binding binding, boolean finished) {}

    /** The authoritative content_audit_log.wx_trace_id is VARCHAR(64); never truncate an opaque ID. */
    public static boolean representable(String traceId) {
        return StringUtils.hasText(traceId) && traceId.codePointCount(0, traceId.length()) <= 64;
    }

    public void bind(String traceId, Long auditLogId, AuditScene scene, Long targetId) {
        if (!representable(traceId)) {
            throw ContractProblemException.externalServiceUnavailable("微信多媒体审核未返回有效 traceId");
        }
        String value;
        try {
            value = json.writeValueAsString(new Binding(auditLogId, scene, targetId));
        } catch (JsonProcessingException failure) {
            log.warn("审核目标绑定序列化失败，回调将从数据库恢复，auditLogId={}", auditLogId);
            return;
        }
        redis.set(RedisKeyConstant.wxAuditTrace(traceId), value, RedisKeyConstant.WX_AUDIT_TRACE_TTL);
    }

    Optional<Match> resolve(String traceId) {
        var hint = cachedBinding(traceId);
        var match = lookup(traceId);
        if (hint.isPresent() && match.isPresent() && !hint.get().equals(match.get().binding())) {
            // A conflicting hint is disposable, but do not redirect this delivery to another target.
            remove(traceId);
            throw new IllegalStateException("微信审核 trace 缓存与登记不一致");
        }
        return match;
    }

    private Optional<Binding> cachedBinding(String traceId) {
        String raw = redis.getString(RedisKeyConstant.wxAuditTrace(traceId));
        if (StringUtils.hasText(raw)) {
            try {
                Binding binding = json.readValue(raw, Binding.class);
                if (binding != null && binding.complete()) {
                    return Optional.of(binding);
                }
            } catch (JsonProcessingException failure) {
                log.warn("解析审核目标绑定失败，忽略缓存提示");
            }
            remove(traceId);
        }
        return Optional.empty();
    }

    /** Absence can mean an early callback. Read errors must reach the callback protocol as failures. */
    Optional<Match> lookup(String traceId) {
        var rows = logs.selectWechatTraceCandidates(traceId);
        if (rows.isEmpty()) return Optional.empty();
        if (rows.size() != 1) throw new IllegalStateException("微信审核 trace 归属不唯一");
        var row = rows.get(0);
        var binding = new Binding(row.getId(), AuditScene.fromCode(row.getTargetType()), row.getTargetId());
        // The database collation may compare opaque provider IDs less strictly than String.equals.
        if (!traceId.equals(row.getWxTraceId()) || !binding.complete()) {
            throw new IllegalStateException("微信审核 trace 归属无效");
        }
        Integer status = row.getFinalResult();
        boolean finished = Integer.valueOf(AuditStatus.PASS.getCode()).equals(status)
                || Integer.valueOf(AuditStatus.REJECT.getCode()).equals(status);
        if (!finished && !Integer.valueOf(AuditStatus.PENDING.getCode()).equals(status)) {
            throw new IllegalStateException("微信审核记录状态无效");
        }
        return Optional.of(new Match(binding, finished));
    }

    void remove(String traceId) {
        redis.delete(RedisKeyConstant.wxAuditTrace(traceId));
    }
}
