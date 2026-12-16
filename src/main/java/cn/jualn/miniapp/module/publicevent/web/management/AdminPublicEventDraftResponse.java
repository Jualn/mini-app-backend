package cn.jualn.miniapp.module.publicevent.web.management;

import cn.jualn.miniapp.module.publicevent.web.PublicEventDetailResponse;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import lombok.Data;

@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class AdminPublicEventDraftResponse {
    private String title;
    private String summary;
    private String coverAttachmentId;
    private String type;
    private String sourceName;
    private String sourceUrl;
    private String officialUrl;
    private List<PublicEventDetailResponse.TimelineNode> timeline;
    private List<PublicEventDetailResponse.Section> sections;
    private List<PublicEventDetailResponse.Action> actions;
    private List<PublicEventDetailResponse.Contact> contacts;
    private List<AttachmentLink> attachments;

    public record AttachmentLink(String attachmentId, int displayOrder) {}
}
