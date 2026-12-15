package cn.jualn.miniapp.module.report.service.personal;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.module.report.enums.ReportStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 本人举报筛选。举报人仅来自当前账号。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PersonalReportQuery {

    private TargetType targetType;

    private Long targetId;

    private ReportStatus status;

    private Long lastId;

    private Integer pageSize;
}
