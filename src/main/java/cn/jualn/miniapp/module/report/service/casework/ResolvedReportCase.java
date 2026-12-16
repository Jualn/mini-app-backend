package cn.jualn.miniapp.module.report.service.casework;

import cn.jualn.miniapp.module.report.model.ReportStatus;
import java.time.LocalDateTime;
import java.util.List;

/** One locked coverage set and the effect actually applied, not the requested action. */
record ResolvedReportCase(String targetType, long targetId, List<Long> reportIds, ReportStatus decision,
                          TargetEffect effect, long handlerId, String remark, LocalDateTime handledAt) {
    enum TargetEffect { UNAVAILABLE, RETAINED, TAKEN_DOWN }

    ResolvedReportCase {
        reportIds = List.copyOf(reportIds);
    }

    String decisionCode() {
        return decision == ReportStatus.VIOLATION_HANDLED ? "violation" : "normal";
    }

    String contentAction() {
        return effect == TargetEffect.TAKEN_DOWN ? "TAKE_DOWN" : "NONE";
    }

    String outcome() {
        if (effect == TargetEffect.UNAVAILABLE) return "TARGET_UNAVAILABLE";
        if (decision == ReportStatus.NORMAL_HANDLED) return "NOT_UPHELD";
        return effect == TargetEffect.TAKEN_DOWN ? "UPHELD_HIDDEN" : "UPHELD_RETAINED";
    }
}
