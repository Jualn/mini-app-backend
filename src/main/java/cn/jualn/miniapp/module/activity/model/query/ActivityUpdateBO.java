package cn.jualn.miniapp.module.activity.model.query;

import cn.jualn.miniapp.module.media.model.attachment.AttachmentDeclaration;
import cn.jualn.miniapp.module.media.model.attachment.ReplaceAttachments;
import cn.jualn.miniapp.module.timeline.bo.TimelineItemBO;
import cn.jualn.miniapp.module.timeline.bo.TimelineSaveBO;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 活动更新业务对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ActivityUpdateBO {
    private Integer startPrecision;
    private Integer endPrecision;
    private String timeDescription;
    private Integer registrationStartPrecision;
    private Integer registrationEndPrecision;
    private java.time.LocalDateTime registrationStart;
    private java.time.LocalDateTime registrationEnd;

    private java.util.List<cn.jualn.miniapp.module.eventcontent.model.EventContentSection> sections;
    private java.util.List<cn.jualn.miniapp.module.eventcontent.model.EventParticipationAction> actions;


    private Long id;
    private String title;
    private String content;
    private String location;
    private Integer category;
    private String organizer;
    private String contactInfo;
    private String joinMethod;
    private String qrcodeUrl;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private LocalDateTime enrollDeadline;
    private Integer maxParticipants;

    private List<AttachmentDeclaration> attachmentItems;
    private List<TimelineItemBO> timelineItems;
}