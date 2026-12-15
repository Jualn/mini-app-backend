package cn.jualn.miniapp.module.audit.service.media;

import cn.jualn.miniapp.module.audit.model.AuditScene;
import cn.jualn.miniapp.module.audit.model.AuditStatus;
import cn.jualn.miniapp.module.audit.service.completion.AuditResultPersistenceService;
import java.util.EnumSet;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/** Owns scene-specific interpretation and completion, never publication of the target. */
@Slf4j
@Service
@RequiredArgsConstructor
public class MediaAuditResults {
    private static final Set<AuditScene> REQUIRE_DEFINITIVE_RESULT = EnumSet.of(
            AuditScene.USER_AVATAR, AuditScene.USER_BACKGROUND, AuditScene.ARTICLE, AuditScene.POST_EDIT,
            AuditScene.OFFICIAL_CONTENT_CANDIDATE, AuditScene.POINTS_MATERIAL, AuditScene.LEARNING_TASK_MATERIAL);

    private final MediaAuditTraces traces;
    private final AuditResultPersistenceService persistence;

    /** evidenceJson is the existing persisted provider evidence, not a substitute for typed decision facts. */
    public record Observation(String traceId, String overallSuggestion, String firstDetailSuggestion,
                              Integer label, boolean successful, boolean detailsSuccessful,
                              boolean allDetailsPassed, String evidenceJson) {
        boolean definitive() {
            return successful && detailsSuccessful
                    && ("pass".equals(overallSuggestion) && allDetailsPassed
                        || "risky".equals(overallSuggestion) || "reject".equals(overallSuggestion));
        }
    }

    public void accept(Observation observation) {
        if (observation == null || !StringUtils.hasText(observation.traceId())) {
            log.warn("traceId 为空，忽略回调");
            return;
        }
        String traceId = observation.traceId();
        var binding = traces.resolve(traceId);
        if (binding == null) {
            log.warn("trace 未绑定目标（redis+db 都未找到），traceId={}", traceId);
            return;
        }
        // Partial evidence must leave candidates pending, including their binding for a later decision.
        if (REQUIRE_DEFINITIVE_RESULT.contains(binding.auditScene()) && !observation.definitive()) return;
        String suggestion = StringUtils.hasText(observation.overallSuggestion())
                ? observation.overallSuggestion() : observation.firstDetailSuggestion();
        AuditStatus status = "pass".equalsIgnoreCase(suggestion) ? AuditStatus.PASS : AuditStatus.REJECT;
        String reason = status == AuditStatus.PASS ? null
                : String.format("微信审核拒绝：suggest=%s, label=%s", suggestion,
                        observation.label() == null ? "unknown" : observation.label());
        boolean completed = persistence.completeMedia(binding.auditLogId(), binding.auditScene(), binding.targetId(),
                traceId, status, observation.evidenceJson(), reason);
        traces.remove(traceId);
        if (!completed) {
            log.debug("重复或过期回调，auditLogId={}, traceId={}", binding.auditLogId(), traceId);
            return;
        }
        log.info("回调处理完成，auditLogId={}, traceId={}, auditScene={}, targetId={}, result={}",
                binding.auditLogId(), traceId, binding.auditScene(), binding.targetId(), status.getDesc());
    }
}
