package cn.jualn.miniapp.module.audit.service.review;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class ReviewQueueQuery {
    private String keyword;
    private String growthType;
    private String growthOrganizationId;
    private String targetType;
    private String riskLevel;
    private String tab;
    private String sort;
    private String cursor;
    private Integer pageSize;
}
