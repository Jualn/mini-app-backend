package cn.jualn.miniapp.module.learningtask;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.article.mapper.ArticleCategoryMapper;
import cn.jualn.miniapp.module.article.mapper.ArticlePublisherMapper;
import cn.jualn.miniapp.module.audit.service.candidate.LearningTaskTextSafetyCheckService;
import cn.jualn.miniapp.module.authorization.mapper.RbacMapper;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.authorization.service.access.RbacAuthorizationReader;
import cn.jualn.miniapp.module.authorization.service.catalog.RbacCatalog;
import cn.jualn.miniapp.module.authorization.support.AuthorizationPermissions;
import cn.jualn.miniapp.module.content.service.target.GrowthManagementTargets;
import cn.jualn.miniapp.module.content.service.notification.GrowthNotificationAccess;
import cn.jualn.miniapp.module.learningtask.service.access.CurrentTaskAuthority;
import cn.jualn.miniapp.module.learningtask.service.access.LearningTaskAuthorizationPolicy;
import cn.jualn.miniapp.module.learningtask.service.access.LearningTaskScopePolicy;
import cn.jualn.miniapp.module.learningtask.service.assignment.LearningTaskResponsibilities;
import cn.jualn.miniapp.module.learningtask.service.audience.LearningTaskRecipientDisplays;
import cn.jualn.miniapp.module.learningtask.service.credit.PlanTaskCredits;
import cn.jualn.miniapp.module.learningtask.service.draft.PublicTaskArticles;
import cn.jualn.miniapp.module.learningtask.service.notification.DurableTaskNoticeAcceptance;
import cn.jualn.miniapp.module.learningtask.service.notification.LearningTaskNotifications;
import cn.jualn.miniapp.module.learningtask.service.notification.LearningTaskReminderHandler;
import cn.jualn.miniapp.module.learningtask.service.submission.LearningTaskFiles;
import cn.jualn.miniapp.module.learningtask.service.submission.PrivateTaskMaterials;
import cn.jualn.miniapp.module.learningtask.service.submission.TrustedTaskTextScreening;
import cn.jualn.miniapp.module.media.service.learning.LearningMaterialService;
import cn.jualn.miniapp.module.notify.channel.NotificationChannels;
import cn.jualn.miniapp.module.notify.web.catalog.NotificationCatalogConverter;
import cn.jualn.miniapp.module.notify.mapper.NotificationMapper;
import cn.jualn.miniapp.module.notify.api.NotifyService;
import cn.jualn.miniapp.module.notify.service.capability.NotificationCatalogQueries;
import cn.jualn.miniapp.module.notify.service.inbox.NotificationInboxService;
import cn.jualn.miniapp.module.person.mapper.LearningRecipientMapper;
import cn.jualn.miniapp.module.person.mapper.ManagedPersonMapper;
import cn.jualn.miniapp.module.person.service.access.LearningRecipientReader;
import cn.jualn.miniapp.module.points.api.LearningCreditAccounting;
import cn.jualn.miniapp.module.post.service.growth.GrowthRecordAccess;
import cn.jualn.miniapp.module.user.mapper.UserProfileMapper;
import cn.jualn.miniapp.module.user.service.recipient.UserLearningTaskRecipientService;
import cn.jualn.miniapp.module.user.service.identity.MiniProgramIdentity;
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

/** Isolated wiring: actual LT/User/RBAC/Notification/Job persistence, file transfers and point ledger writes are outside this fixture. */
@TestConfiguration
@Import({cn.jualn.miniapp.module.person.service.access.PersonAuthorityGate.class,cn.jualn.miniapp.module.admin.operation.AdminAuditTestConfiguration.class,LearningTaskScopePolicy.class,
        cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes.class,cn.jualn.miniapp.module.person.service.facts.PersonCatalog.class,
        LearningTaskRecipientDisplays.class, LearningRecipientReader.class,
        NotificationChannels.class, NotificationCatalogQueries.class,
        cn.jualn.miniapp.module.user.service.account.UserCurrentLoginAccess.class,
        cn.jualn.miniapp.module.authorization.service.access.TransactionalAuthorization.class,
        cn.jualn.miniapp.module.authorization.service.duty.UnifiedDutyReader.class,cn.jualn.miniapp.module.authorization.service.catalog.UnifiedDutyCatalog.class,
        cn.jualn.miniapp.module.authorization.service.governance.UnifiedAuthorizationService.class,
        CurrentAuthorization.class,RbacAuthorizationReader.class,AuthorizationPermissions.class,LearningTaskAuthorizationPolicy.class,
        CurrentTaskAuthority.class, LearningTaskResponsibilities.class, PublicTaskArticles.class, LearningTaskFiles.class, PrivateTaskMaterials.class, TrustedTaskTextScreening.class, PlanTaskCredits.class, DurableTaskNoticeAcceptance.class,LearningTaskTextSafetyCheckService.class,UserLearningTaskRecipientService.class,
        LearningTaskNotifications.class,NotificationInboxService.class,cn.jualn.miniapp.infrastructure.async.job.JobService.class,
        LearningTaskReminderHandler.class,
        cn.jualn.miniapp.infrastructure.async.job.JobClaimService.class,
        cn.jualn.miniapp.module.notify.service.inbox.NotificationCenterServiceImpl.class,
        cn.jualn.miniapp.module.notify.service.inbox.NotificationSnapshotProjection.class,
        cn.jualn.miniapp.module.notify.service.inbox.NotificationStreamCursorCodec.class,
        cn.jualn.miniapp.module.notify.web.inbox.CanonicalNotificationController.class})
class LearningTaskVerticalTestBeans {
    @Bean io.micrometer.core.instrument.MeterRegistry meters() { return new io.micrometer.core.instrument.simple.SimpleMeterRegistry(); }
    @Bean cn.jualn.miniapp.infrastructure.cache.RedisService redisProjection() { return mock(cn.jualn.miniapp.infrastructure.cache.RedisService.class); }
    @Bean cn.jualn.miniapp.module.notify.service.inbox.PersonalNotificationInbox notificationCompatibility() { return mock(cn.jualn.miniapp.module.notify.service.inbox.PersonalNotificationInbox.class); }
    @Bean cn.jualn.miniapp.module.notify.service.preference.NotificationPreferences notificationPreferences() { return mock(cn.jualn.miniapp.module.notify.service.preference.NotificationPreferences.class); }
    @Bean cn.jualn.miniapp.module.notify.service.capability.NotificationCapabilityQueries notificationCapabilities() { return mock(cn.jualn.miniapp.module.notify.service.capability.NotificationCapabilityQueries.class); }
    @Bean cn.jualn.miniapp.module.notify.web.personal.NotificationPersonalConverter personalConverter() { return new cn.jualn.miniapp.module.notify.web.personal.NotificationPersonalConverter(); }

    @Bean cn.jualn.miniapp.module.notify.web.inbox.NotificationCenterConverter centerConverter() { return org.mapstruct.factory.Mappers.getMapper(cn.jualn.miniapp.module.notify.web.inbox.NotificationCenterConverter.class); }
    // A LearningTask notice must never need post/comment ownership resolution.
    @Bean GrowthNotificationAccess notificationContentAccess() {
        return new GrowthNotificationAccess(mock(GrowthManagementTargets.class, call -> {
            throw new AssertionError("Unexpected growth target in learning notice: " + call.getMethod());
        }), mock(GrowthRecordAccess.class, call -> {
            throw new AssertionError("Unexpected growth permission lookup: " + call.getMethod());
        }));
    }
    @Bean NotificationCatalogConverter notificationCatalogConverter() {
        return org.mapstruct.factory.Mappers.getMapper(NotificationCatalogConverter.class);
    }
    @Bean MapperFactoryBean<ArticlePublisherMapper> articlePublisherMapper(SqlSessionFactory sessions) {
        return mapper(ArticlePublisherMapper.class, sessions);
    }
    @Bean MapperFactoryBean<ArticleCategoryMapper> articleCategoryMapper(SqlSessionFactory sessions) {
        return mapper(ArticleCategoryMapper.class, sessions);
    }
    @Bean MapperFactoryBean<LearningRecipientMapper> learningRecipientMapper(SqlSessionFactory sessions) {
        return mapper(LearningRecipientMapper.class, sessions);
    }
    // Existing vertical fixtures never search by identifier; fail if this dependency is unexpectedly used.
    @Bean cn.jualn.miniapp.module.person.service.profile.ManagedPersonIdentifierService managedPersonIdentifiers() {
        return mock(cn.jualn.miniapp.module.person.service.profile.ManagedPersonIdentifierService.class, call -> {
            throw new AssertionError("Unexpected identifier lookup in learning fixture: " + call.getMethod());
        });
    }
    @Bean MapperFactoryBean<ManagedPersonMapper> managedPersonMapper(SqlSessionFactory sessions) {
        return mapper(ManagedPersonMapper.class, sessions);
    }
    // The vertical HTTP scenarios are text-only, with no ledger selection. Never fake a successful
    // file transfer or credit posting if a scenario starts to exercise either provider.
    @Bean LearningMaterialService privateFiles() {
        return mock(LearningMaterialService.class, call -> {
            throw new AssertionError("Unexpected file operation in draft fixture: " + call.getMethod());
        });
    }
    @Bean LearningCreditAccounting creditLedger() {
        return mock(LearningCreditAccounting.class, call -> {
            throw new AssertionError("Unexpected ledger operation in draft fixture: " + call.getMethod());
        });
    }
    @Bean RbacCatalog testCatalog() { return new RbacCatalog(); }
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
    @Bean MiniProgramIdentity userFacade(UserProfileMapper mapper) {
        MiniProgramIdentity users=mock(MiniProgramIdentity.class);
        org.mockito.Mockito.when(users.getMiniOpenid(org.mockito.ArgumentMatchers.any())).thenAnswer(invocation -> mapper.selectMiniOpenid(invocation.getArgument(0)));
        return users;
    }
    @Bean cn.jualn.miniapp.module.user.service.account.UserAccountService accounts(UserProfileMapper mapper) {
        var accounts=mock(cn.jualn.miniapp.module.user.service.account.UserAccountService.class);
        org.mockito.Mockito.doAnswer(invocation -> {
            if(!Integer.valueOf(1).equals(mapper.selectStatusById(invocation.getArgument(0)))) {
                throw ContractProblemException.forbidden("无权限访问");
            }
            return null;
        }).when(accounts).assertLoginAllowed(org.mockito.ArgumentMatchers.any());
        return accounts;
    }
    @Bean cn.jualn.miniapp.module.user.service.profile.PublicProfiles profiles() { return mock(cn.jualn.miniapp.module.user.service.profile.PublicProfiles.class); }
    @Bean TransactionTemplate transactionTemplate(PlatformTransactionManager manager) { return new TransactionTemplate(manager); }
    @Bean NotifyService notifications(NotificationMapper mapper,
            cn.jualn.miniapp.infrastructure.async.job.JobService jobs,ObjectMapper json,UserProfileMapper profiles) {
        return new cn.jualn.miniapp.module.notify.service.producer.NotificationProducer(
                    mock(cn.jualn.miniapp.module.notify.mapper.NotifyPlanMapper.class),
                    java.util.List.of(new cn.jualn.miniapp.module.activity.service.notification.ActivityNotificationSource(mock(cn.jualn.miniapp.module.activity.service.notification.ActivityEnrollmentService.class),mock(cn.jualn.miniapp.module.timeline.service.TimelineService.class)),new cn.jualn.miniapp.module.publicevent.service.subscription.PublicEventNotificationSource(mock(cn.jualn.miniapp.module.publicevent.service.subscription.PublicEventSubscriptionService.class))),
                    jobs,
                    new cn.jualn.miniapp.module.notify.service.creation.NotificationCreationService(mapper,
                new io.micrometer.core.instrument.simple.SimpleMeterRegistry(),
                mock(cn.jualn.miniapp.module.notify.service.delivery.NotificationDeliveryService.class),
                mock(cn.jualn.miniapp.infrastructure.cache.RedisService.class),
                mock(cn.jualn.miniapp.module.subject.service.SubjectExistenceService.class),
                json,
                mock(cn.jualn.miniapp.module.notify.mapper.NotificationPreferenceMapper.class),
                new cn.jualn.miniapp.module.user.service.recipient.UserNotificationIdentityService(profiles),
                java.util.List.of(new cn.jualn.miniapp.module.activity.service.notification.ActivityNotificationSource(mock(cn.jualn.miniapp.module.activity.service.notification.ActivityEnrollmentService.class),mock(cn.jualn.miniapp.module.timeline.service.TimelineService.class)),new cn.jualn.miniapp.module.publicevent.service.subscription.PublicEventNotificationSource(mock(cn.jualn.miniapp.module.publicevent.service.subscription.PublicEventSubscriptionService.class)))),
                    mock(cn.jualn.miniapp.module.notify.service.reminder.ReminderReconcileService.class));
    }
}
