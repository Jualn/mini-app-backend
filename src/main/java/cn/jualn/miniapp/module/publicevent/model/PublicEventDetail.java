package cn.jualn.miniapp.module.publicevent.model;

import cn.jualn.miniapp.module.eventcontent.model.EventParticipationAction;
import cn.jualn.miniapp.module.eventcontent.model.EventContact;
import cn.jualn.miniapp.module.eventcontent.model.EventContentSection;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentMetadata;
import cn.jualn.miniapp.module.timeline.model.TimelineFact;
import java.time.LocalDateTime;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 事项详情的公共事实；公开读取按需补充联系人、个人点赞和订阅状态。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PublicEventDetail {
    private TimelineFact cardTimeline;
    private String contactsJson;
    private List<EventContact> contacts;
    private Long contractVersion;
    private Integer lifecycleStatus;
    private String sourceName;
    private String sourceUrl;
    private Boolean liked;
    private Boolean subscribed;
    private LocalDateTime updatedAt;
    private LocalDateTime createdAt;
    private Long coverAttachmentId;
    private LocalDateTime cancelledAt;
    private String cancelReason;

    private Integer publishStatus;

    private String summary;
    private Integer eventType;
    private String editionLabel;

    private List<EventContentSection> sections;
    private List<EventParticipationAction> actions;

    private Long id;
    private String title;
    private String officialUrl;
    private Integer commentCount;
    private Integer likeCount;
    private Integer viewCount;
    private LocalDateTime publishedAt;

    private List<AttachmentMetadata> attachmentItems;
    /** 事项时间线节点列表 */
    private List<TimelineFact> timelineItems;
}
