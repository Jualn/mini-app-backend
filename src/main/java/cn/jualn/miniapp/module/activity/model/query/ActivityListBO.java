package cn.jualn.miniapp.module.activity.model.query;

import cn.jualn.miniapp.module.activity.model.ActivityCategory;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import cn.jualn.miniapp.module.media.bo.MediaAttachmentBO;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ActivityListBO {
    private com.fasterxml.jackson.databind.JsonNode units;
    private Boolean allowRegistrationAfterStart;
    private String stageState;

    private cn.jualn.miniapp.module.timeline.bo.TimelineFactBO cardTimeline;
    private Integer lifecycleStatus;
    private String audienceDepartmentIds;
    private String participationState;
    private Long submittedCount;
    private java.time.LocalDateTime evaluatedAt;
    private Integer publishStatus;

    private String summary;
    private String audienceSummary;
    private Integer registrationMode;
    private Integer participantMode;
    private Integer capacity;
    private Integer capacityUnit;
    private Long coverAttachmentId;
    private MediaAttachmentBO coverAttachment;
    private Long id;
    private String title;
    private String location;
    private ActivityCategory category;
    private String organizer;
    private LocalDateTime publishedAt;
}
