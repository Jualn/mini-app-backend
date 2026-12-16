package cn.jualn.miniapp.module.report.service.casework;

import cn.jualn.miniapp.module.report.model.ReportStatus;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class ResolveReportCommand {
    public static final int MIN_REMARK_CODE_POINTS = 4;
    public static final int MAX_REMARK_CODE_POINTS = 255;
    public static final String REMARK_LENGTH_MESSAGE =
            "结案备注长度必须在" + MIN_REMARK_CODE_POINTS + "到" + MAX_REMARK_CODE_POINTS + "个字符之间";

    private Long operatorId;
    private String targetType;
    private Long targetId;
    private ReportStatus decision;
    private String remark;
    private String contentAction;
}
