package cn.jualn.miniapp.module.notify.service;

import cn.jualn.miniapp.module.notify.api.NotificationSource;
import cn.jualn.miniapp.module.notify.api.NotifyService;
import cn.jualn.miniapp.module.notify.service.creation.NotificationAcceptance;

import cn.jualn.miniapp.infrastructure.async.job.JobService;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.notify.async.ActivityBusinessNotificationJobHandler;
import cn.jualn.miniapp.module.notify.async.BusinessNotificationJobHandler;
import cn.jualn.miniapp.module.notify.async.NotificationPlanJobHandler;
import cn.jualn.miniapp.module.notify.async.NotificationPlanJobPayload;
import cn.jualn.miniapp.module.notify.async.ReminderCatchUpJobHandler;
import cn.jualn.miniapp.module.notify.async.ReminderCatchUpPayload;
import cn.jualn.miniapp.module.notify.service.inbox.LegacyInboxMapping;
import cn.jualn.miniapp.module.notify.mapper.NotificationMapper;
import cn.jualn.miniapp.module.notify.mapper.NotifyPlanMapper;
import cn.jualn.miniapp.module.notify.service.reminder.ReminderReconcileService;
import cn.jualn.miniapp.module.notify.reminder.ReminderSubjectStatus;
import cn.jualn.miniapp.module.notify.service.fanout.NotificationFanOut;
import cn.jualn.miniapp.module.notify.service.producer.NotificationProducer;
import cn.jualn.miniapp.module.notify.service.inbox.LegacyNotificationInbox;
import cn.jualn.miniapp.module.user.service.recipient.BroadcastRecipients;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.aop.support.AopUtils;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;

class NotificationFanOutSpringTest {
    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement
    static class Transactions {}

    @Test
    void handlersUseTheWorkerProxyIndependentlyOfProducerAndInbox() {
        try (var context = new AnnotationConfigApplicationContext()) {
            var transactions = mock(PlatformTransactionManager.class);
            var transaction = new SimpleTransactionStatus();
            when(transactions.getTransaction(any())).thenReturn(transaction);
            context.registerBean(PlatformTransactionManager.class, () -> transactions);
            context.registerBean(TransactionTemplate.class, () -> new TransactionTemplate(transactions));
            context.registerBean(SimpleMeterRegistry.class, () -> new SimpleMeterRegistry());
            context.register(Transactions.class, NotificationProducer.class, NotificationFanOut.class,
                    LegacyNotificationInbox.class, ActivityBusinessNotificationJobHandler.class,
                    BusinessNotificationJobHandler.class, ReminderCatchUpJobHandler.class, NotificationPlanJobHandler.class);
            stub(context, NotificationMapper.class);
            stub(context, NotifyPlanMapper.class);
            stub(context, NotificationSource.class);
            stub(context, ReminderSubjectStatus.class);
            stub(context, BroadcastRecipients.class);
            stub(context, JobService.class);
            stub(context, NotificationAcceptance.class);
            stub(context, ReminderReconcileService.class);
            stub(context, RedisService.class);
            stub(context, LegacyInboxMapping.class);
            context.refresh();

            assertTrue(AopUtils.isAopProxy(context.getBean(NotifyService.class)));
            assertTrue(AopUtils.isAopProxy(context.getBean(NotificationFanOut.class)));
            assertTrue(AopUtils.isAopProxy(context.getBean(LegacyNotificationInbox.class)));
            context.getBean(NotificationPlanJobHandler.class).handle(new NotificationPlanJobPayload(19L));
            verify(context.getBean(NotifyPlanMapper.class)).selectById(19L);
            context.getBean(ReminderCatchUpJobHandler.class).handle(new ReminderCatchUpPayload(1, 2, null));
            verify(transactions).getTransaction(argThat(definition ->
                    definition.getIsolationLevel() == TransactionDefinition.ISOLATION_READ_COMMITTED));
            verify(transactions).commit(transaction);
            verifyNoInteractions(context.getBean(NotificationAcceptance.class));
        }
    }

    private static <T> void stub(AnnotationConfigApplicationContext context, Class<T> type) {
        context.registerBean(type, () -> mock(type));
    }
}
