package cn.jualn.miniapp.module.report.service.personal;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.report.model.ReportReason;
import cn.jualn.miniapp.module.report.model.ReportStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.http.HttpStatus;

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

    /** A historical handled status alone cannot prove the actual outcome. */
    public String outcomeForReporter() {
        if (outcome != null) return outcome;
        if (status == ReportStatus.PENDING) return "PENDING";
        throw new ContractProblemException(HttpStatus.SERVICE_UNAVAILABLE, "/problems/service-unavailable",
                "Historical report outcome cannot be established");
    }
}
