package cn.jualn.miniapp.module.person.web.roster;

import cn.jualn.miniapp.module.person.api.PersonCohort;
import cn.jualn.miniapp.module.person.service.roster.PartyCohorts;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalDate;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record PartyCohortResponse(String cohortId, String organizationId, String stageId, int number, LocalDate startsOn) {
    static PartyCohortResponse from(PersonCohort cohort) {
        if (cohort == null) return null;
        return new PartyCohortResponse(cohort.cohortId(), cohort.organizationId(), cohort.stageId(),
                cohort.number(), cohort.startsOn());
    }

    public record Page(List<PartyCohortResponse> items, int page, int pageSize, long totalItems) {
        static Page from(PartyCohorts.Page result) {
            return new Page(result.items().stream().map(PartyCohortResponse::from).toList(),
                    result.page(), result.pageSize(), result.totalItems());
        }
    }
}
