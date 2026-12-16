package cn.jualn.miniapp.module.publicevent.service.query;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.eventcontent.service.EventContentService;
import cn.jualn.miniapp.module.media.api.MediaQueries;
import cn.jualn.miniapp.module.publicevent.entity.PublicEvent;
import cn.jualn.miniapp.module.publicevent.mapper.PublicEventMapper;
import cn.jualn.miniapp.module.publicevent.model.PublicEventDetail;
import cn.jualn.miniapp.module.publicevent.service.projection.PublicEventProjection;
import cn.jualn.miniapp.module.timeline.service.CardTimelinePolicy;
import cn.jualn.miniapp.module.timeline.service.TimelineService;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 模块内复用已获准读取或已上锁的主体，管理端不读取个人互动或订阅状态。 */
@Service
@RequiredArgsConstructor
public class PublicEventDetails {
    private final EventContentService eventContentService;
    private final PublicEventProjection examConverter;
    private final MediaQueries mediaQueries;
    private final TimelineService timelineService;
    private final PublicEventMapper events;

    public PublicEventDetail load(PublicEvent exam) {
        PublicEventDetail detail = examConverter.toDetail(exam);
        detail.setLikeCount(events.countLikes(exam.getId()));
        detail.setAttachmentItems(mediaQueries.listAttachments(TargetType.EXAM, exam.getId()));
        detail.setTimelineItems(timelineService.listTimelinesByTarget(TargetType.EXAM, exam.getId()));
        detail.setCardTimeline(CardTimelinePolicy.select(detail.getTimelineItems(),
                LocalDateTime.now(TimeConfig.BUSINESS_ZONE)));
        detail.setSections(eventContentService.sections(TargetType.EXAM, exam.getId()));
        detail.setActions(eventContentService.actions(TargetType.EXAM, exam.getId()));
        return detail;
    }
}
