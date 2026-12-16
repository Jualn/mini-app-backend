package cn.jualn.miniapp.module.report.web.casework;

import cn.jualn.miniapp.module.report.service.casework.ResolveReportCommand;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;
import org.hibernate.validator.constraints.CodePointLength;

@Data
public class AdminReportCaseDecisionRequest {
    @NotBlank(message = "案件结论不能为空")
    @Pattern(regexp = "violation|normal", message = "案件结论不合法")
    private String decision;

    @NotBlank(message = "结案备注不能为空")
    @CodePointLength(min = ResolveReportCommand.MIN_REMARK_CODE_POINTS,
            max = ResolveReportCommand.MAX_REMARK_CODE_POINTS, message = ResolveReportCommand.REMARK_LENGTH_MESSAGE)
    @Pattern(regexp = "[^\\p{Cs}]*", message = "结案备注包含无效字符")
    private String remark;
    @jakarta.validation.constraints.Pattern(regexp="NONE|TAKE_DOWN")
    private String contentAction;
}
