package cn.jualn.miniapp.module.activity.web.management;

import lombok.Builder;
import lombok.Data;

import java.time.OffsetDateTime;

@com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
@Data
@Builder
public class AdminActivityListVO {
    private com.fasterxml.jackson.databind.JsonNode owner;
    private cn.jualn.miniapp.module.activity.model.management.VolunteerProgress volunteerSummary;

    private OffsetDateTime deletedAt;
    private cn.jualn.miniapp.module.activity.web.query.ActivitySummaryVO.Availability stage;
    private cn.jualn.miniapp.module.timeline.api.schedule.TimelineScheduleResponse mainSchedule;
    private String activityId;
    private String title;
    private String publishStatus;
    private String lifecycleStatus;
    private OffsetDateTime updatedAt;
}
