package cn.jualn.miniapp.module.publicevent.service.management;

import cn.jualn.miniapp.module.eventcontent.model.EventParticipationAction;
import cn.jualn.miniapp.module.eventcontent.model.EventContentSection;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentLink;
import cn.jualn.miniapp.module.timeline.model.TimelineNodeDraft;
import java.util.List;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class SavePublicEventDraftCommand {
    private Long id;
    private Long operatorId;
    private boolean canonicalFullReplacement;
    private String title;
    private String summary;
    private Integer eventType;
    private String sourceName;
    private String sourceUrl;
    private String officialUrl;
    private Long coverAttachmentId;
    private String contactsJson;
    private List<EventContentSection> sections;
    private List<EventParticipationAction> actions;
    private List<AttachmentLink> attachmentLinks;
    private List<TimelineNodeDraft> timeline;
}
