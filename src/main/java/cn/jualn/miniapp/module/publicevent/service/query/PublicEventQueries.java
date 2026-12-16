package cn.jualn.miniapp.module.publicevent.service.query;

import cn.jualn.miniapp.common.constant.UserContext;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.eventcontent.service.EventContactCodec;
import cn.jualn.miniapp.module.interact.service.like.InteractionLikeQueries;
import cn.jualn.miniapp.module.publicevent.entity.PublicEvent;
import cn.jualn.miniapp.module.publicevent.mapper.PublicEventMapper;
import cn.jualn.miniapp.module.publicevent.model.PublicEventDetail;
import cn.jualn.miniapp.module.publicevent.model.PublicEventSummary;
import cn.jualn.miniapp.module.publicevent.service.projection.PublicEventProjection;
import cn.jualn.miniapp.module.publicevent.service.subscription.PublicEventSubscriptionService;
import cn.jualn.miniapp.module.timeline.bo.TimelineFactBO;
import cn.jualn.miniapp.module.timeline.service.CardTimelinePolicy;
import cn.jualn.miniapp.module.timeline.service.TimelineService;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 公开公共事项查询；包内详情组装不补充个人互动状态。 */
@Service
@RequiredArgsConstructor
public class PublicEventQueries {
    private final PublicEventDetails details;
    private final PublicEventMapper examInfoMapper;
    private final PublicEventProjection examConverter;
    private final TimelineService timelineService;
    private final InteractionLikeQueries interactService;
    private final PublicEventSubscriptionService examSubscriptionService;
    private final EventContactCodec eventContactCodec;

    /** 当前发布资格下的公共详情及联系人表示。 */
    public PublicEventDetail getPublicEventResource(Long id) {
        PublicEventDetail detail = getExamDetail(id);
        detail.setContacts(eventContactCodec.read(detail.getContactsJson(), null, null, null));
        return detail;
    }

    /** 校验发布资格后才读取子项和当前用户的个人关系。 */
    PublicEventDetail getExamDetail(Long id) {
        PublicEvent exam = examInfoMapper.selectByIdNotDeleted(id);
        PublicEventPublicAccess.requirePublished(exam);
        PublicEventDetail detail = details.load(exam);
        Long userId = UserContext.getUserId();
        detail.setLiked(userId != null && interactService.isLiked(TargetType.EXAM, id));
        detail.setSubscribed(userId != null && examSubscriptionService.isSubscribed(id));
        return detail;
    }

    /** 游标仅在查询边界解码，不把上次 ID 或历史审核状态混入筛选条件。 */
    public PublicEventPage pagePublicEventResources(PublicEventListQuery command) {
        Long lastId = PublicEventCursorCodec.decode(command);
        int pageSize = command.getPageSize() == null ? 20 : command.getPageSize();
        String keyword = command.getKeyword();
        if (keyword != null && keyword.isBlank()) {
            keyword = null;
        }

        // 多取一条用于判断是否还有下一页。
        List<PublicEvent> examInfos = examInfoMapper.selectPageExams(
                command.getEventType(),
                command.getLifecycleStatus(),
                keyword,
                lastId,
                pageSize + 1
        );
        boolean hasMore = examInfos.size() > pageSize;
        if (hasMore) {
            examInfos = examInfos.subList(0, pageSize);
        }

        List<PublicEventSummary> list = examConverter.toSummaries(examInfos);
        Map<Long, List<TimelineFactBO>> timelines =
                timelineService.listTimelinesByTargets(TargetType.EXAM, list.stream().map(PublicEventSummary::getId).toList());
        LocalDateTime now = LocalDateTime.now(TimeConfig.BUSINESS_ZONE);
        for (PublicEventSummary item : list) {
            item.setCardTimeline(CardTimelinePolicy.select(
                    timelines.getOrDefault(item.getId(), List.of()), now));
        }
        String nextCursor = hasMore && !list.isEmpty()
                ? PublicEventCursorCodec.encode(command, list.get(list.size() - 1).getId()) : null;
        return new PublicEventPage(list, nextCursor);
    }
}
