package cn.jualn.miniapp.module.report.service.casework;

import cn.jualn.miniapp.module.report.model.ReportStatus;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class ResolveReportCommand {
    private Long operatorId;
    private String targetType;
    private Long targetId;
    private ReportStatus decision;
    private String remark;
    private String contentAction;
}
