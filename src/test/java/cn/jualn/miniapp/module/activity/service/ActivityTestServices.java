package cn.jualn.miniapp.module.activity.service;

import cn.jualn.miniapp.module.activity.service.management.ActivityAdminQueries;
import cn.jualn.miniapp.module.activity.service.management.ActivityDraftService;
import cn.jualn.miniapp.module.activity.service.management.ActivityLifecycleService;
import cn.jualn.miniapp.module.activity.service.management.ActivityReviewService;
import cn.jualn.miniapp.module.activity.service.notification.ActivityEnrollmentService;
import cn.jualn.miniapp.module.activity.service.query.ActivityPublicHistory;
import cn.jualn.miniapp.module.activity.service.query.ActivityQueries;
import cn.jualn.miniapp.module.activity.service.registration.ActivityParticipationPolicy;
import cn.jualn.miniapp.module.activity.service.registration.ActivityRegistrationService;

import cn.jualn.miniapp.module.eventcontent.service.EventContactCodec;
import cn.jualn.miniapp.module.eventcontent.service.EventContentService;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.activity.service.query.ActivityReadModelMapper;
import cn.jualn.miniapp.module.activity.mapper.ActivityMapper;
import cn.jualn.miniapp.module.interact.service.like.InteractionLikeQueries;
import cn.jualn.miniapp.module.media.api.MediaService;
import cn.jualn.miniapp.module.notify.api.NotifyService;
import cn.jualn.miniapp.module.timeline.service.TimelineService;
import cn.jualn.miniapp.module.user.service.profile.PublicProfiles;
import java.util.*;

import cn.jualn.miniapp.module.activity.service.management.ActivityServiceImpl;

/** Test wiring only; assertions call the individual production capability. Audit/review collaborators are explicit doubles. */
public class ActivityTestServices {
    private ActivityQueries queries;
    private ActivityAdminQueries adminQueries;
    private ActivityLifecycleService lifecycle;
    private ActivityDraftService drafts;
    private ActivityReviewService reviews;
    private ActivityServiceImpl legacy;

    public ActivityTestServices(cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization authorization,
            EventContentService eventContentService,
            ActivityMapper activityMapper,
            ActivityReadModelMapper activityConverter,
            ActivityEnrollmentService activityEnrollmentService,
            MediaService mediaService,
            cn.jualn.miniapp.module.media.api.MediaQueries mediaQueries,
            PublicProfiles userService,
            TimelineService timelineService,
            RedisService redisService,
            InteractionLikeQueries interactService,
            NotifyService notifyService,
            EventContactCodec eventContactCodec,
            ActivityParticipationPolicy participationPolicy,
            ActivityRegistrationService activityRegistrationService) {
        queries = new ActivityQueries(publicVisibility(), publicParticipation(), eventContentService, activityMapper, activityConverter, activityEnrollmentService, mediaQueries, userService, timelineService, redisService, interactService, eventContactCodec, participationPolicy, activityRegistrationService);
        adminQueries = new ActivityAdminQueries(publicParticipation(), authorization, eventContentService, activityMapper, activityEnrollmentService, mediaQueries, timelineService);
        lifecycle = new ActivityLifecycleService(publicParticipation(), authorization, eventContentService, activityMapper, org.mockito.Mockito.mock(ActivityPublicHistory.class), timelineService, redisService, notifyService, participationPolicy, adminQueries);
        drafts = new ActivityDraftService(publicParticipation(), authorization, eventContentService, activityMapper, org.mockito.Mockito.mock(ActivityPublicHistory.class), mediaService, timelineService, redisService, activityRegistrationService, lifecycle, adminQueries, org.mockito.Mockito.mock(cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal.class));
        reviews = new ActivityReviewService(authorization);
        legacy = new ActivityServiceImpl();
        managementAudit(org.mockito.Mockito.mock(cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal.class));
        var provider = org.mockito.Mockito.mock(org.springframework.beans.factory.ObjectProvider.class,
                invocation -> org.mockito.Mockito.mock(cn.jualn.miniapp.module.audit.service.safety.ContentSafetyInvalidation.class));
        org.springframework.test.util.ReflectionTestUtils.setField(lifecycle, "safetyReviews", provider);
    }

    public void managementAudit(cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal audit) {
        org.springframework.test.util.ReflectionTestUtils.setField(drafts, "managementAudit", audit);
        org.springframework.test.util.ReflectionTestUtils.setField(lifecycle, "managementAudit", audit);
    }

    public ActivityTestServices transactions(org.springframework.transaction.PlatformTransactionManager manager) {
        drafts = proxy(drafts, manager);
        lifecycle = proxy(lifecycle, manager);
        return this;
    }
    @SuppressWarnings("unchecked")
    private <T> T proxy(T target, org.springframework.transaction.PlatformTransactionManager manager) {
        var proxy = new org.springframework.aop.framework.ProxyFactory(target);
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new org.springframework.transaction.interceptor.TransactionInterceptor(manager, new org.springframework.transaction.annotation.AnnotationTransactionAttributeSource()));
        return (T) proxy.getProxy();
    }

    public ActivityQueries queries() { return queries; }

    public ActivityAdminQueries adminQueries() { return adminQueries; }

    public ActivityLifecycleService lifecycle() { return lifecycle; }

    public ActivityDraftService drafts() { return drafts; }

    public ActivityReviewService reviews() { return reviews; }

    public ActivityServiceImpl legacy() { return legacy; }

    public static cn.jualn.miniapp.module.activity.service.participation.ActivityParticipationManagement publicParticipation() {
        var participation = org.mockito.Mockito.mock(cn.jualn.miniapp.module.activity.service.participation.ActivityParticipationManagement.class);
        org.mockito.Mockito.lenient().when(participation.adminScope(org.mockito.ArgumentMatchers.anyLong()))
                .thenReturn(new cn.jualn.miniapp.module.activity.model.ActivityAdminScope(true, java.util.Map.of()));
        return participation;
    }

    public static cn.jualn.miniapp.module.activity.api.ActivityVisibility publicVisibility() {
        var visibility = org.mockito.Mockito.mock(cn.jualn.miniapp.module.activity.api.ActivityVisibility.class);
        org.mockito.Mockito.lenient().when(visibility.visible(org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.nullable(Long.class))).thenReturn(true);
        org.mockito.Mockito.lenient().when(visibility.visibleUsers(org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.anyList())).thenAnswer(call -> call.getArgument(1));
        org.mockito.Mockito.lenient().when(visibility.audience(org.mockito.ArgumentMatchers.nullable(Long.class)))
                .thenReturn(new cn.jualn.miniapp.module.activity.api.ParticipationAudience(null, java.util.List.of()));
        return visibility;
    }
}
