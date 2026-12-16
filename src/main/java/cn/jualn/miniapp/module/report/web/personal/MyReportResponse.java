package cn.jualn.miniapp.module.report.web.personal;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.module.report.model.ReportReason;
import cn.jualn.miniapp.module.report.model.ReportStatus;
import cn.jualn.miniapp.module.report.service.personal.PersonalReport;
import java.time.LocalDateTime;

/** Explicit projection: no management remarks, evidence, handler or target content. */
public record MyReportResponse(Long id, TargetType targetType, Long targetId, ReportReason reason, String remark,
                               ReportStatus status, LocalDateTime createdAt, LocalDateTime handledAt, String outcome) {
    static MyReportResponse from(PersonalReport report) {
        return new MyReportResponse(report.getId(), report.getTargetType(), report.getTargetId(),
                report.getReason(), report.getRemark(), report.getStatus(), report.getCreatedAt(),
                report.getHandledAt(), report.outcomeForReporter());
    }
}
