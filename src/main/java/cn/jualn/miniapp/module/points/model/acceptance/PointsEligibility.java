package cn.jualn.miniapp.module.points.model.acceptance;

import java.time.LocalDateTime;

public record PointsEligibility(boolean eligible,LocalDateTime evaluatedAt,String reason) {
    public PointsEligibility(boolean eligible,LocalDateTime evaluatedAt) {this(eligible,evaluatedAt,eligible?null:"BUSINESS_STAGE_INELIGIBLE");}
}
