package cn.jualn.miniapp.module.activity.web.registration;

import cn.jualn.miniapp.module.activity.web.query.ActivitySummaryVO;
import com.fasterxml.jackson.annotation.JsonInclude;
import cn.jualn.miniapp.module.timeline.api.schedule.TimelineScheduleResponse;
public record MyActivityRegistrationItemVO(RegisteredActivitySummary activity, PersonalRegistrationVO registration, String registrationEtag) {
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RegisteredActivitySummary(String activityId, String title, String category, String organizer,
            String primaryLocation, TimelineScheduleResponse mainSchedule, String publishStatus, String lifecycleStatus,
            String publicAccess, ActivitySummaryVO.Availability stage) { }
}
