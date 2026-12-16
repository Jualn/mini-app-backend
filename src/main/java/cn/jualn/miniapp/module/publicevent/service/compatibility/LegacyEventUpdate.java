package cn.jualn.miniapp.module.publicevent.service.compatibility;

import cn.jualn.miniapp.module.eventcontent.model.EventParticipationAction;
import cn.jualn.miniapp.module.eventcontent.model.EventContentSection;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentDeclaration;
import cn.jualn.miniapp.module.timeline.model.TimelineNodeDraft;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 仅保留旧写入入参形状，普通用户写入一律拒绝；这些时间字段不进入 Timeline。 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LegacyEventUpdate {
    private Integer startPrecision;
    private Integer endPrecision;
    private String timeDescription;
    private Integer registrationStartPrecision;
    private Integer registrationEndPrecision;
    private LocalDateTime startTime;
    private LocalDateTime endTime;

    private String summary;
    private Integer eventType;
    private String editionLabel;

    private List<EventContentSection> sections;
    private List<EventParticipationAction> actions;

    private Long id;
    private String title;
    private Integer category;
    private String content;
    private LocalDateTime registrationStart;
    private LocalDateTime registrationEnd;
    private LocalDate examDate;
    private LocalDate examDateEnd;
    private String officialUrl;

    private List<TimelineNodeDraft> timelineItems;
    private List<AttachmentDeclaration> attachmentItems;
}
