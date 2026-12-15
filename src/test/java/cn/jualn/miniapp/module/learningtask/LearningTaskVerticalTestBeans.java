package cn.jualn.miniapp.module.learningtask;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.audit.service.LearningTaskTextSafetyCheckService;
import cn.jualn.miniapp.module.authorization.mapper.RbacMapper;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.authorization.service.access.RbacAuthorizationReader;
import cn.jualn.miniapp.module.authorization.service.catalog.RbacCatalog;
import cn.jualn.miniapp.module.authorization.support.AuthorizationPermissions;
import cn.jualn.miniapp.module.learningtask.service.access.CurrentTaskAuthority;
import cn.jualn.miniapp.module.learningtask.service.access.LearningTaskAuthorizationPolicy;
import cn.jualn.miniapp.module.learningtask.service.access.LearningTaskScopePolicy;
import cn.jualn.miniapp.module.learningtask.service.assignment.LearningTaskResponsibilities;
import cn.jualn.miniapp.module.learningtask.service.credit.PlanTaskCredits;
import cn.jualn.miniapp.module.learningtask.service.draft.PublicTaskArticles;
import cn.jualn.miniapp.module.learningtask.service.notification.DurableTaskNoticeAcceptance;
import cn.jualn.miniapp.module.learningtask.service.notification.LearningTaskNotifications;
import cn.jualn.miniapp.module.learningtask.service.notification.LearningTaskReminderHandler;
import cn.jualn.miniapp.module.learningtask.service.submission.PrivateTaskMaterials;
import cn.jualn.miniapp.module.learningtask.service.submission.TrustedTaskTextScreening;
import cn.jualn.miniapp.module.notify.mapper.NotificationMapper;
import cn.jualn.miniapp.module.notify.service.NotifyService;
import cn.jualn.miniapp.module.notify.service.inbox.NotificationInboxService;
import cn.jualn.miniapp.module.user.mapper.UserProfileMapper;
import cn.jualn.miniapp.module.user.service.UserLearningTaskRecipientService;
import cn.jualn.miniapp.module.user.service.UserWechatIdentityService;
import cn.jualn.miniapp.third.wx.client.WxClient;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.ibatis.session.SqlSessionFactory;
import org.mybatis.spring.mapper.MapperFactoryBean;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.mockito.Mockito.mock;

/** Isolated wiring: actual LT/User/RBAC/Notification/Job persistence, only Wx and cache are external doubles. */
@TestConfiguration
@Import({cn.jualn.miniapp.module.person.service.access.PersonAuthorityGate.class,cn.jualn.miniapp.module.admin.operation.AdminAuditTestConfiguration.class,LearningTaskScopePolicy.class,
        cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes.class,cn.jualn.miniapp.module.person.service.facts.PersonCatalog.class,
        cn.jualn.miniapp.module.user.service.UserCurrentLoginAccess.class,
        cn.jualn.miniapp.module.authorization.service.access.TransactionalAuthorization.class,
        cn.jualn.miniapp.module.authorization.service.duty.UnifiedDutyReader.class,cn.jualn.miniapp.module.authorization.service.catalog.UnifiedDutyCatalog.class,
        cn.jualn.miniapp.module.authorization.service.governance.UnifiedAuthorizationService.class,
        CurrentAuthorization.class,RbacAuthorizationReader.class,AuthorizationPermissions.class,LearningTaskAuthorizationPolicy.class,
        CurrentTaskAuthority.class, LearningTaskResponsibilities.class, PublicTaskArticles.class, PrivateTaskMaterials.class, TrustedTaskTextScreening.class, PlanTaskCredits.class, DurableTaskNoticeAcceptance.class,LearningTaskTextSafetyCheckService.class,UserLearningTaskRecipientService.class,
        LearningTaskNotifications.class,NotificationInboxService.class,cn.jualn.miniapp.infrastructure.async.job.JobService.class,
        LearningTaskReminderHandler.class,
        cn.jualn.miniapp.infrastructure.async.job.JobClaimService.class,
        cn.jualn.miniapp.module.notify.service.inbox.NotificationCenterServiceImpl.class,
        cn.jualn.miniapp.module.notify.service.inbox.NotificationSnapshotProjection.class,
        cn.jualn.miniapp.module.notify.service.inbox.NotificationStreamCursorCodec.class,
        cn.jualn.miniapp.module.notify.controller.CanonicalNotificationController.class})
class LearningTaskVerticalTestBeans {
    @Bean io.micrometer.core.instrument.MeterRegistry meters() { return new io.micrometer.core.instrument.simple.SimpleMeterRegistry(); }
    @Bean cn.jualn.miniapp.infrastructure.cache.RedisService redisProjection() { return mock(cn.jualn.miniapp.infrastructure.cache.RedisService.class); }
    @Bean cn.jualn.miniapp.module.notify.service.inbox.PersonalNotificationInbox notificationCompatibility() { return mock(cn.jualn.miniapp.module.notify.service.inbox.PersonalNotificationInbox.class); }
    @Bean cn.jualn.miniapp.module.notify.service.preference.NotificationPreferences notificationPreferences() { return mock(cn.jualn.miniapp.module.notify.service.preference.NotificationPreferences.class); }
    @Bean cn.jualn.miniapp.module.notify.service.capability.NotificationCapabilityQueries notificationCapabilities() { return mock(cn.jualn.miniapp.module.notify.service.capability.NotificationCapabilityQueries.class); }
    @Bean cn.jualn.miniapp.module.notify.converter.NotificationPersonalConverter personalConverter() { return new cn.jualn.miniapp.module.notify.converter.NotificationPersonalConverter(); }

    @Bean cn.jualn.miniapp.module.notify.converter.NotificationCenterConverter centerConverter() { return org.mapstruct.factory.Mappers.getMapper(cn.jualn.miniapp.module.notify.converter.NotificationCenterConverter.class); }
    @Bean RbacCatalog testCatalog() throws Exception {
        var constructor=RbacCatalog.class.getDeclaredConstructor(java.util.Set.class); constructor.setAccessible(true);
        java.util.Set<String> codes=new java.util.HashSet<>();
        try(var input=new org.springframework.core.io.ClassPathResource("rbac/rbac-v1.json").getInputStream()) {
            var artifact=new ObjectMapper().readTree(input);
            for(var permission:artifact.get("permissions")) { codes.add(permission.get("code").asText()); }
        }
        return constructor.newInstance(codes); // TEST ONLY support manifest; production constructor remains closed.
    }
    @Bean MapperFactoryBean<cn.jualn.miniapp.module.person.mapper.PersonMapper> personMapper(SqlSessionFactory s){return mapper(cn.jualn.miniapp.module.person.mapper.PersonMapper.class,s);}
    @Bean MapperFactoryBean<cn.jualn.miniapp.module.person.mapper.PersonBusinessMapper> businessMapper(SqlSessionFactory s){return mapper(cn.jualn.miniapp.module.person.mapper.PersonBusinessMapper.class,s);}
    @Bean MapperFactoryBean<cn.jualn.miniapp.module.authorization.mapper.UnifiedMapper> unifiedMapper(SqlSessionFactory s){return mapper(cn.jualn.miniapp.module.authorization.mapper.UnifiedMapper.class,s);}
    @Bean MapperFactoryBean<RbacMapper> rbacMapper(SqlSessionFactory sessions) { return mapper(RbacMapper.class,sessions); }
    @Bean MapperFactoryBean<UserProfileMapper> userMapper(SqlSessionFactory sessions) { return mapper(UserProfileMapper.class,sessions); }
    @Bean MapperFactoryBean<NotificationMapper> notificationMapper(SqlSessionFactory sessions) { return mapper(NotificationMapper.class,sessions); }
    @Bean MapperFactoryBean<cn.jualn.miniapp.infrastructure.async.job.AsyncJobMapper> jobMapper(SqlSessionFactory sessions) {
        return mapper(cn.jualn.miniapp.infrastructure.async.job.AsyncJobMapper.class,sessions);
    }
    private <T> MapperFactoryBean<T> mapper(Class<T> type,SqlSessionFactory sessions) {
        var factory=new MapperFactoryBean<>(type); factory.setSqlSessionFactory(sessions); return factory;
    }
    @Bean WxClient wx() { return mock(WxClient.class); }
    @Bean UserWechatIdentityService userFacade(UserProfileMapper mapper) {
        UserWechatIdentityService users=mock(UserWechatIdentityService.class);
        org.mockito.Mockito.when(users.getMiniOpenid(org.mockito.ArgumentMatchers.any())).thenAnswer(invocation -> mapper.selectMiniOpenid(invocation.getArgument(0)));
        return users;
    }
    @Bean cn.jualn.miniapp.module.user.service.UserAccountService accounts(UserProfileMapper mapper) {
        var accounts=mock(cn.jualn.miniapp.module.user.service.UserAccountService.class);
        org.mockito.Mockito.doAnswer(invocation -> {
            if(!Integer.valueOf(1).equals(mapper.selectStatusById(invocation.getArgument(0)))) {
                throw ContractProblemException.forbidden("无权限访问");
            }
            return null;
        }).when(accounts).assertLoginAllowed(org.mockito.ArgumentMatchers.any());
        return accounts;
    }
    @Bean cn.jualn.miniapp.module.user.service.UserService profiles() { return mock(cn.jualn.miniapp.module.user.service.UserService.class); }
    @Bean TransactionTemplate transactionTemplate(PlatformTransactionManager manager) { return new TransactionTemplate(manager); }
    @Bean NotifyService notifications(NotificationMapper mapper,NotificationInboxService inbox,
            cn.jualn.miniapp.infrastructure.async.job.JobService jobs,ObjectMapper json,TransactionTemplate transactions,cn.jualn.miniapp.module.user.service.UserService users,UserProfileMapper profiles) {
        return new cn.jualn.miniapp.module.notify.service.impl.NotifyServiceImpl(mapper,
                    new io.micrometer.core.instrument.simple.SimpleMeterRegistry(),
                    mock(cn.jualn.miniapp.module.notify.mapper.NotifyPlanMapper.class),
                    users,
                    java.util.List.of(new cn.jualn.miniapp.module.activity.service.notification.ActivityNotificationSource(mock(cn.jualn.miniapp.module.activity.service.notification.ActivityEnrollmentService.class),mock(cn.jualn.miniapp.module.timeline.service.TimelineService.class)),new cn.jualn.miniapp.module.publicevent.service.PublicEventNotificationSource(mock(cn.jualn.miniapp.module.publicevent.service.PublicEventSubscriptionService.class))),
                    mock(cn.jualn.miniapp.infrastructure.cache.RedisService.class),
                    mock(cn.jualn.miniapp.module.notify.converter.NotifyConverter.class),
                    jobs,
                    transactions,
                    new cn.jualn.miniapp.module.notify.service.impl.NotificationCreationService(mapper,
                new io.micrometer.core.instrument.simple.SimpleMeterRegistry(),
                inbox,
                mock(cn.jualn.miniapp.module.notify.service.NotificationDeliveryService.class),
                mock(cn.jualn.miniapp.infrastructure.cache.RedisService.class),
                mock(cn.jualn.miniapp.module.subject.service.SubjectExistenceService.class),
                json,
                mock(cn.jualn.miniapp.module.notify.mapper.NotificationPreferenceMapper.class),
                new cn.jualn.miniapp.module.user.service.UserNotificationIdentityService(profiles),
                java.util.List.of(new cn.jualn.miniapp.module.activity.service.notification.ActivityNotificationSource(mock(cn.jualn.miniapp.module.activity.service.notification.ActivityEnrollmentService.class),mock(cn.jualn.miniapp.module.timeline.service.TimelineService.class)),new cn.jualn.miniapp.module.publicevent.service.PublicEventNotificationSource(mock(cn.jualn.miniapp.module.publicevent.service.PublicEventSubscriptionService.class)))),
                    java.util.List.of(),
                    mock(cn.jualn.miniapp.module.notify.reminder.ReminderReconcileService.class));
    }
}
