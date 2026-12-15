package cn.jualn.miniapp.module.audit.service.media;

import cn.jualn.miniapp.common.constant.RedisKeyConstant;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.audit.entity.ContentAuditLog;
import cn.jualn.miniapp.module.audit.enums.AuditScene;
import cn.jualn.miniapp.module.audit.enums.AuditStatus;
import cn.jualn.miniapp.module.audit.mapper.ContentAuditLogMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** A trace cache accelerates routing; only the conditional audit-log write can finalize a result. */
@Slf4j
@Component
@RequiredArgsConstructor
public class MediaAuditTraces {
    private final ContentAuditLogMapper logs;
    private final RedisService redis;
    private final ObjectMapper json;

    // Preserve the Redis representation of existing in-flight submissions.
    record Binding(Long auditLogId, AuditScene auditScene, Long targetId) {}

    public void bind(String traceId, Long auditLogId, AuditScene scene, Long targetId) {
        if (!StringUtils.hasText(traceId)) {
            throw ContractProblemException.externalServiceUnavailable("微信多媒体审核未返回 traceId");
        }
        String value;
        try {
            value = json.writeValueAsString(new Binding(auditLogId, scene, targetId));
        } catch (JsonProcessingException failure) {
            log.warn("审核目标绑定序列化失败，traceId={}", traceId, failure);
            value = "{}";
        }
        redis.set(RedisKeyConstant.wxAuditTrace(traceId), value, RedisKeyConstant.WX_AUDIT_TRACE_TTL);
    }

    Binding resolve(String traceId) {
        String raw = redis.getString(RedisKeyConstant.wxAuditTrace(traceId));
        if (StringUtils.hasText(raw)) {
            try {
                Binding binding = json.readValue(raw, Binding.class);
                if (binding != null && binding.auditLogId() != null) return binding;
            } catch (JsonProcessingException failure) {
                log.warn("解析审核目标绑定失败，traceId={}", traceId, failure);
                remove(traceId);
            }
        }
        try {
            ContentAuditLog row = logs.selectOne(new LambdaQueryWrapper<ContentAuditLog>()
                    .eq(ContentAuditLog::getWxTraceId, traceId)
                    .eq(ContentAuditLog::getFinalResult, AuditStatus.PENDING.getCode())
                    .last("LIMIT 1"));
            if (row == null) return null;
            AuditScene scene = AuditScene.fromCode(row.getTargetType());
            if (scene == null) {
                log.warn("未识别的 auditSceneCode={}, traceId={}", row.getTargetType(), traceId);
                return null;
            }
            log.debug("从db恢复trace绑定，traceId={}, auditScene={}, targetId={}", traceId, scene, row.getTargetId());
            return new Binding(row.getId(), scene, row.getTargetId());
        } catch (Exception failure) {
            log.warn("从DB查询审核目标绑定失败，traceId={}", traceId, failure);
            return null;
        }
    }

    void remove(String traceId) {
        redis.delete(RedisKeyConstant.wxAuditTrace(traceId));
    }
}
