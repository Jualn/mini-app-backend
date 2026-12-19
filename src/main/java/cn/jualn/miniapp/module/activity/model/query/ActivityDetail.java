package cn.jualn.miniapp.module.activity.model.query;

import cn.jualn.miniapp.module.activity.model.registration.ActivityRegistrationForm;

import cn.jualn.miniapp.module.activity.model.ActivityCategory;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentMetadata;
import cn.jualn.miniapp.module.timeline.model.TimelineFact;
import cn.jualn.miniapp.module.user.model.UserBrief;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 活动详情内部对象。
 *
 * @author miniapp
 * @since 2026-04-28
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ActivityDetail {
    private com.fasterxml.jackson.databind.JsonNode units;
    private com.fasterxml.jackson.databind.JsonNode participation;
    private Boolean allowRegistrationAfterStart;
    private String stageState;

    private TimelineFact cardTimeline;
    private Boolean liked;
    private Boolean enrolled;
    private Integer lifecycleStatus;
    private String contactsJson;
    private String audienceDepartmentIds;
    private java.util.List<cn.jualn.miniapp.module.eventcontent.model.EventContact> contacts;
    private ActivityRegistrationForm registrationForm;
    private String participationState;
    private Long submittedCount;
    private java.time.LocalDateTime evaluatedAt;
    private String activityPhase;
    private String registrationStatus;

    private Integer publishStatus;

    private String summary;
    private String audienceSummary;
    private Integer registrationMode;
    private Integer participantMode;
    private Integer capacityUnit;
    private Integer capacity;
    private Long coverAttachmentId;

    private java.util.List<cn.jualn.miniapp.module.eventcontent.model.EventContentSection> sections;
    private java.util.List<cn.jualn.miniapp.module.eventcontent.model.EventParticipationAction> actions;


    private Long id;
    private Long userId;
    private String title;
    private String location;
    private ActivityCategory category;
    private String organizer;
    private Integer commentCount;
    private Integer likeCount;
    private Integer viewCount;
    private LocalDateTime publishedAt;

    // 其他业务相关内容
    private UserBrief author;
    private List<AttachmentMetadata> attachmentItems;
    private List<TimelineFact> timelineItems;
}
