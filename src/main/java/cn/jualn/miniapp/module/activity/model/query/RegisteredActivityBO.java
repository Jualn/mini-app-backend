package cn.jualn.miniapp.module.activity.model.query;
import cn.jualn.miniapp.module.timeline.model.TimelineFact;
public record RegisteredActivityBO(Long activityId, String title, Integer category, String organizer,
        String primaryLocation, TimelineFact mainSchedule, Integer publishStatus, Integer lifecycleStatus,
        String publicAccess, String stageState, java.time.LocalDateTime evaluatedAt) { }
