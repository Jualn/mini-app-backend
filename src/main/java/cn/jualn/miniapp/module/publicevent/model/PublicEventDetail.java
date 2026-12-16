package cn.jualn.miniapp.module.publicevent.model;

import cn.jualn.miniapp.module.eventcontent.bo.EventActionBO;
import cn.jualn.miniapp.module.eventcontent.bo.EventContactBO;
import cn.jualn.miniapp.module.eventcontent.bo.EventSectionBO;
import cn.jualn.miniapp.module.media.bo.MediaAttachmentBO;
import cn.jualn.miniapp.module.timeline.bo.TimelineFactBO;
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
    private TimelineFactBO cardTimeline;
    private String contactsJson;
    private List<EventContactBO> contacts;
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

    private List<EventSectionBO> sections;
    private List<EventActionBO> actions;

    private Long id;
    private String title;
    private String officialUrl;
    private Integer commentCount;
    private Integer likeCount;
    private Integer viewCount;
    private LocalDateTime publishedAt;

    private List<MediaAttachmentBO> attachmentItems;
    /** 事项时间线节点列表 */
    private List<TimelineFactBO> timelineItems;
}
