package cn.jualn.miniapp.module.report.service.casework;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class ReportCaseQuery {
    private String keyword;
    private String growthType;
    private String growthOrganizationId;
    private String status;
    private String targetType;
    private String reason;
    private String cursor;
    private Integer pageSize;
}
