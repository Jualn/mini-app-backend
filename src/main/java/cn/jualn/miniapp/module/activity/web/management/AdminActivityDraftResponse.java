package cn.jualn.miniapp.module.activity.web.management;

import cn.jualn.miniapp.module.activity.web.query.ActivityDetailResponse;
import cn.jualn.miniapp.module.activity.web.query.ActivitySummaryVO;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;
import java.util.List;
import lombok.Data;

@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class AdminActivityDraftResponse {
    private com.fasterxml.jackson.databind.JsonNode management;
    private com.fasterxml.jackson.databind.JsonNode participationPlan;
    private Boolean allowRegistrationAfterStart;

    private String title;
    private String summary;
    private String coverAttachmentId;
    private String category;
    private String organizer;
    private ActivitySummaryVO.AudienceScope audienceScope;
    private String audienceSummary;
    private String primaryLocation;
    private String registrationMode;
    private String participantMode;
    private Integer capacity;
    private String capacityUnit;
    private ActivityDetailResponse.RegistrationForm registrationForm;
    private List<ActivityDetailResponse.TimelineNode> timeline;
    private List<ActivityDetailResponse.Section> sections;
    private List<ActivityDetailResponse.Action> actions;
    private List<ActivityDetailResponse.Contact> contacts;
    private List<AttachmentLink> attachments;

    public record AttachmentLink(String attachmentId, int displayOrder) {
    }
}
