package cn.jualn.miniapp.module.report.service.personal;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.module.report.enums.ReportReason;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 举报受理输入。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateReportCommand {

    private TargetType targetType;

    private Long targetId;

    private ReportReason reason;

    private String remark;
}
