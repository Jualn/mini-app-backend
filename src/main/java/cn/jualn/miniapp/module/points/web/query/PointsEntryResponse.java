package cn.jualn.miniapp.module.points.web.query;

import cn.jualn.miniapp.module.points.api.LearningCreditAccounting.CreditPeriod;
import cn.jualn.miniapp.module.points.api.LearningCreditAccounting.PlanRevision;
import cn.jualn.miniapp.module.points.model.PointsPage.PageResult;
import cn.jualn.miniapp.module.points.service.entry.PointsEntrySource;
import cn.jualn.miniapp.module.points.service.entry.PointsQueryService.EntryDetail;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalDate;

import static cn.jualn.miniapp.module.points.model.PointsCalendar.wireTime;

/** Personal and management lists share this representation, not their authorization or selection rules. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PointsEntryResponse(String entryId, String personId, String organizationId, PlanRevision plan, String project,
                                  LocalDate creditedOn, CreditPeriod scopePeriod, PointsEntrySource source, String state,
                                  String reasonCode, String title, String statusText, String points, Integer minutes,
                                  String postedAt, String updatedAt, String version, String previousPoints, String changeReason) {
    public static PointsEntryResponse from(EntryDetail value) {
        return new PointsEntryResponse(value.entryId(), value.personId(), value.organizationId(), value.plan(),
                value.project(), value.creditedOn(), value.scopePeriod(), value.source(), value.state(), value.reasonCode(),
                value.title(), value.statusText(), value.points(), value.minutes(), wireTime(value.postedAt()),
                wireTime(value.updatedAt()), value.version(), value.previousPoints(), value.changeReason());
    }

    public static PageResult<PointsEntryResponse> from(PageResult<EntryDetail> result) {
        return new PageResult<>(result.items().stream().map(PointsEntryResponse::from).toList(), result.nextCursor());
    }
}
