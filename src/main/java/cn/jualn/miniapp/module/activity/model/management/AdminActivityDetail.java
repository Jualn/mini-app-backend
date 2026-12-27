package cn.jualn.miniapp.module.activity.model.management;

import cn.jualn.miniapp.module.activity.model.ActivityCategory;
import cn.jualn.miniapp.module.activity.model.ActivityStatus;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentMetadata;
import cn.jualn.miniapp.module.timeline.model.TimelineFact;
import cn.jualn.miniapp.module.user.model.UserBrief;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
public class AdminActivityDetail {
    private com.fasterxml.jackson.databind.JsonNode management;
    private com.fasterxml.jackson.databind.JsonNode participationPlan;
    private String serviceItemId;
    private java.util.List<java.util.Map<String,String>> sessionBindings;
    private java.util.List<java.util.Map<String,String>> attendancePeople;
    private Boolean allowRegistrationAfterStart;
    private java.time.LocalDateTime deletedAt;
    private Long deletedBy;

    private Long contractVersion;
    private Integer lifecycleStatus;
    private String formVersion;
    private com.fasterxml.jackson.databind.JsonNode formSchema;
    private Integer registrationLimit;
    private java.time.LocalDateTime cancelledAt;
    private String cancelReason;

    private Integer publishStatus;
    private String activityPhase;
    private String registrationStatus;

    private Integer startPrecision;
    private Integer endPrecision;
    private String timeDescription;
    private Integer registrationStartPrecision;
    private Integer registrationEndPrecision;
    private java.time.LocalDateTime registrationStart;
    private java.time.LocalDateTime registrationEnd;

    private String summary;
    private String audienceSummary;
    private String audienceDepartmentIds;
    private String contactsJson;
    private Integer registrationMode;
    private Integer participantMode;
    private Integer capacityUnit;
    private Integer officialCapacity;
    private Long coverAttachmentId;
    private java.util.List<cn.jualn.miniapp.module.eventcontent.model.EventContentSection> sections;
    private java.util.List<cn.jualn.miniapp.module.eventcontent.model.EventParticipationAction> actions;


    private Long id;
    private Long userId;
    private String title;
    private String content;
    private String location;
    private ActivityCategory category;
    private ActivityStatus status;
    private Integer auditStatus;
    private String rejectReason;
    private String organizer;
    private String contactName;
    private String contactPhone;
    private String joinMethod;
    private String qrcodeUrl;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private LocalDateTime enrollDeadline;
    private Integer capacity;
    private Boolean pinned;
    private Integer commentCount;
    private Integer likeCount;
    private Integer viewCount;
    private Long subscriberCount;
    private Long notifyEnabledSubscriberCount;
    private LocalDateTime publishedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private UserBrief author;
    private List<AttachmentMetadata> attachments;
    private List<TimelineFact> timeline;
}
