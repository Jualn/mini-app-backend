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

    // A recorded observation can still leave a versioned safety check pending.
    public enum Outcome { RECORDED, ALREADY_FINISHED, INCOMPLETE, UNRESOLVED }

    public Outcome accept(Observation observation) {
        if (observation == null || !MediaAuditTraces.representable(observation.traceId())) {
            throw new IllegalArgumentException("微信媒体审核回调缺少有效 traceId");
        }
        String traceId = observation.traceId();
        // A partial decision may not reach the conditional write. Never acknowledge it on cache evidence alone.
        boolean definitive = observation.definitive();
        var match = definitive ? traces.resolve(traceId) : traces.lookup(traceId);
        if (match.isEmpty()) return Outcome.UNRESOLVED;
        if (match.get().finished()) {
            traces.remove(traceId);
            return Outcome.ALREADY_FINISHED;
        }
        var binding = match.get().binding();
        // Partial evidence must leave candidates pending, including their binding for a later decision.
        if (REQUIRE_DEFINITIVE_RESULT.contains(binding.auditScene()) && !definitive) {
            log.debug("审核证据不完整，保留待审记录，auditLogId={}", binding.auditLogId());
            return Outcome.INCOMPLETE;
        }
        String suggestion = StringUtils.hasText(observation.overallSuggestion())
                ? observation.overallSuggestion() : observation.firstDetailSuggestion();
        AuditStatus status = "pass".equalsIgnoreCase(suggestion) ? AuditStatus.PASS : AuditStatus.REJECT;
        String reason = status == AuditStatus.PASS ? null
                : String.format("微信审核拒绝：suggest=%s, label=%s", suggestion,
                        observation.label() == null ? "unknown" : observation.label());
        boolean completed = persistence.completeMedia(binding.auditLogId(), binding.auditScene(), binding.targetId(),
                traceId, status, observation.evidenceJson(), reason);
        if (!completed) {
            // Concurrent completion is safe only when the same binding is provably terminal.
            var current = traces.lookup(traceId);
            if (current.isEmpty()) return Outcome.UNRESOLVED;
            if (!current.get().binding().equals(binding)) {
                // Discard the disproved hint, but never redirect this observation to another target.
                traces.remove(traceId);
                return Outcome.UNRESOLVED;
            }
            if (!current.get().finished()) return Outcome.UNRESOLVED;
            traces.remove(traceId);
            return Outcome.ALREADY_FINISHED;
        }
        traces.remove(traceId);
        log.debug("微信媒体审核观察已记录，auditLogId={}, auditScene={}", binding.auditLogId(), binding.auditScene());
        return Outcome.RECORDED;
    }
}
