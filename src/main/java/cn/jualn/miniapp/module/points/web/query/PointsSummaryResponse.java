package cn.jualn.miniapp.module.points.web.query;

import cn.jualn.miniapp.module.points.api.LearningCreditAccounting.CreditPeriod;
import cn.jualn.miniapp.module.points.service.entry.PointsProjectSummary;
import cn.jualn.miniapp.module.points.service.entry.PointsQueryService.PersonalSummary;
import cn.jualn.miniapp.module.points.service.entry.PointsQueryService.PlanSummary;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

import static cn.jualn.miniapp.module.points.model.PointsCalendar.wireTime;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record PointsSummaryResponse(PlanSummary plan, CreditPeriod period, String personId, String evaluatedAt,
                                    String totalPoints, List<PointsProjectSummary> projects) {
    public static PointsSummaryResponse from(PersonalSummary value) {
        return new PointsSummaryResponse(value.plan(), value.period(), value.personId(), wireTime(value.evaluatedAt()),
                value.totalPoints(), value.projects());
    }
}
