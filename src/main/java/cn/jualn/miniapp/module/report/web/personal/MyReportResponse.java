package cn.jualn.miniapp.module.report.web.personal;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.module.report.enums.*;
import java.time.LocalDateTime;
/** The reporter projection deliberately has no internal management fields. */
public record MyReportResponse(Long id,TargetType targetType,Long targetId,ReportReason reason,String remark,
        ReportStatus status,LocalDateTime createdAt,LocalDateTime handledAt,String outcome) { }
