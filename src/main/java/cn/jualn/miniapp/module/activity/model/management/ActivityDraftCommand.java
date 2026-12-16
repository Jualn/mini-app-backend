package cn.jualn.miniapp.module.activity.model.management;

import cn.jualn.miniapp.module.activity.model.ActivityCategory;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentLink;
import cn.jualn.miniapp.module.timeline.model.TimelineNodeDraft;
import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class ActivityDraftCommand {
    private com.fasterxml.jackson.databind.JsonNode management;
    private com.fasterxml.jackson.databind.JsonNode participationPlan;
    private Boolean allowRegistrationAfterStart;

    private boolean canonicalFullReplacement;
    private com.fasterxml.jackson.databind.JsonNode formSchema;
    private String summary;
    private String audienceSummary;
    private String audienceDepartmentIds;
    private String contactsJson;
    private Integer registrationMode;
    private Integer participantMode;
    private Integer capacityUnit;
    private Integer capacity;
    private Long coverAttachmentId;
    private java.util.List<cn.jualn.miniapp.module.eventcontent.model.EventContentSection> sections;
    private java.util.List<cn.jualn.miniapp.module.eventcontent.model.EventParticipationAction> actions;


    private Long id;
    private Long operatorId;
    private String title;
    private String location;
    private ActivityCategory category;
    private String organizer;
    private List<TimelineNodeDraft> timelineItems;
    private List<AttachmentLink> attachmentLinks;
}
