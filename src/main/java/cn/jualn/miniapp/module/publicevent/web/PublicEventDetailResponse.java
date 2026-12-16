package cn.jualn.miniapp.module.publicevent.web;

import cn.jualn.miniapp.module.timeline.api.schedule.TimelineScheduleResponse;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
@EqualsAndHashCode(callSuper = true)
public class PublicEventDetailResponse extends PublicEventSummaryResponse {
    private List<TimelineNode> timeline;
    private List<Section> sections;
    private List<Action> actions;
    private List<Contact> contacts;
    private List<Attachment> attachments;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record TimelineNode(String nodeKey, String type, String title, String description,
            TimelineScheduleResponse schedule, String location, int displayOrder) {
    }
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Section(String sectionKey, String title, String content, String format, int displayOrder) {
    }
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Action(String actionKey, String type, String title, String description,
            String url, String attachmentId, int displayOrder) {
    }
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Contact(String contactKey, String name, String contact, String remark) {
    }
}
