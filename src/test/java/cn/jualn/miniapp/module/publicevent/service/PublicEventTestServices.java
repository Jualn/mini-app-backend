package cn.jualn.miniapp.module.publicevent.service;

import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal;
import cn.jualn.miniapp.module.audit.service.safety.ContentSafetyInvalidation;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.eventcontent.service.EventContactCodec;
import cn.jualn.miniapp.module.eventcontent.service.EventContentService;
import cn.jualn.miniapp.module.interact.service.like.InteractionLikeQueries;
import cn.jualn.miniapp.module.media.api.MediaQueries;
import cn.jualn.miniapp.module.media.api.MediaService;
import cn.jualn.miniapp.module.notify.api.NotifyService;
import cn.jualn.miniapp.module.publicevent.mapper.PublicEventMapper;
import cn.jualn.miniapp.module.publicevent.service.management.PublicEventDraftService;
import cn.jualn.miniapp.module.publicevent.service.management.PublicEventLifecycleService;
import cn.jualn.miniapp.module.publicevent.service.management.PublicEventNotifications;
import cn.jualn.miniapp.module.publicevent.service.projection.PublicEventProjection;
import cn.jualn.miniapp.module.publicevent.service.query.PublicEventDetails;
import cn.jualn.miniapp.module.publicevent.service.query.PublicEventQueries;
import cn.jualn.miniapp.module.publicevent.service.subscription.PublicEventSubscriptionService;
import cn.jualn.miniapp.module.timeline.service.TimelineService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.test.util.ReflectionTestUtils;

/** Test wiring only; assertions call the individual production capability. Audit/review collaborators are explicit doubles. */
public class PublicEventTestServices {
    private final PublicEventQueries queries;
    private final PublicEventLifecycleService lifecycle;
    private final PublicEventDraftService drafts;

    public PublicEventTestServices(CurrentAuthorization authorization,
            EventContentService eventContentService,
            PublicEventMapper examInfoMapper,
            PublicEventProjection examConverter,
            MediaService mediaService,
            MediaQueries mediaQueries,
            TimelineService timelineService,
            RedisService redisService,
            InteractionLikeQueries interactService,
            PublicEventSubscriptionService examSubscriptionService,
            NotifyService notifyService,
            EventContactCodec eventContactCodec) {
        var details = new PublicEventDetails(eventContentService, examConverter, mediaQueries, timelineService, examInfoMapper);
        var notifications = new PublicEventNotifications(timelineService, notifyService);
        queries = new PublicEventQueries(details, examInfoMapper, examConverter, timelineService, interactService,
                examSubscriptionService, eventContactCodec);
        lifecycle = new PublicEventLifecycleService(authorization, examInfoMapper, redisService, notifications, details);
        drafts = new PublicEventDraftService(authorization, eventContentService, examInfoMapper, examConverter,
                mediaService, timelineService, lifecycle, details, notifications);
        managementAudit(org.mockito.Mockito.mock(AdminAuditJournal.class));
        var provider = org.mockito.Mockito.mock(ObjectProvider.class,
                invocation -> org.mockito.Mockito.mock(ContentSafetyInvalidation.class));
        ReflectionTestUtils.setField(lifecycle, "safetyReviews", provider);
    }

    public void managementAudit(AdminAuditJournal audit) {
        ReflectionTestUtils.setField(drafts, "managementAudit", audit);
        ReflectionTestUtils.setField(lifecycle, "managementAudit", audit);
    }

    public PublicEventQueries queries() { return queries; }

    public PublicEventLifecycleService lifecycle() { return lifecycle; }

    public PublicEventDraftService drafts() { return drafts; }
}
