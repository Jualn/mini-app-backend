package cn.jualn.miniapp.module.report.service.personal;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.module.report.enums.ReportReason;
import cn.jualn.miniapp.module.report.enums.ReportStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 本人举报结果，不包含处理人及管理备注。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PersonalReport {

    private String outcome;
    private Long id;

    private Long reporterId;

    private TargetType targetType;

    private Long targetId;

    private ReportReason reason;

    private String remark;

    private ReportStatus status;

    private LocalDateTime handledAt;

    private LocalDateTime createdAt;
}
