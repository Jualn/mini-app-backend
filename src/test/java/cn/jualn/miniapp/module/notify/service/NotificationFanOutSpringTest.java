package cn.jualn.miniapp.module.notify.service;

import cn.jualn.miniapp.module.notify.api.NotificationSource;
import cn.jualn.miniapp.module.notify.api.NotifyService;
import cn.jualn.miniapp.module.notify.service.creation.NotificationAcceptance;

import cn.jualn.miniapp.infrastructure.async.job.AsyncJob;
import cn.jualn.miniapp.infrastructure.async.job.JobExecutionContext;
import cn.jualn.miniapp.infrastructure.async.job.JobHandlerRegistry;
import cn.jualn.miniapp.infrastructure.async.job.JobService;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.notify.async.BusinessNotificationJobHandler;
import cn.jualn.miniapp.module.notify.async.NotificationPlanJobHandler;
import cn.jualn.miniapp.module.notify.async.ReminderCatchUpJobHandler;
import cn.jualn.miniapp.module.notify.service.inbox.LegacyInboxMapping;
import cn.jualn.miniapp.module.notify.mapper.NotificationMapper;
import cn.jualn.miniapp.module.notify.mapper.NotifyPlanMapper;
import cn.jualn.miniapp.module.notify.service.reminder.ReminderReconcileService;
import cn.jualn.miniapp.module.notify.reminder.ReminderSubjectStatus;
import cn.jualn.miniapp.module.notify.service.fanout.NotificationFanOut;
import cn.jualn.miniapp.module.notify.service.producer.NotificationProducer;
import cn.jualn.miniapp.module.notify.service.inbox.LegacyNotificationInbox;
import cn.jualn.miniapp.module.user.service.recipient.BroadcastRecipients;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.List;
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
    void handlersUseTheWorkerProxyIndependentlyOfProducerAndInbox() throws Exception {
        try (var context = new AnnotationConfigApplicationContext()) {
            var transactions = mock(PlatformTransactionManager.class);
            var transaction = new SimpleTransactionStatus();
            when(transactions.getTransaction(any())).thenReturn(transaction);
            context.registerBean(PlatformTransactionManager.class, () -> transactions);
            context.registerBean(TransactionTemplate.class, () -> new TransactionTemplate(transactions));
            context.registerBean(SimpleMeterRegistry.class, () -> new SimpleMeterRegistry());
            context.register(Transactions.class, NotificationProducer.class, NotificationFanOut.class,
                    LegacyNotificationInbox.class,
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
            var registry = new JobHandlerRegistry(new ObjectMapper(), List.of(
                    context.getBean(NotificationPlanJobHandler.class),
                    context.getBean(BusinessNotificationJobHandler.class),
                    context.getBean(ReminderCatchUpJobHandler.class)));
            registry.dispatch(job("notification.plan.fanout", "{\"planId\":19}"),
                    mock(JobExecutionContext.class));
            verify(context.getBean(NotifyPlanMapper.class)).selectById(19L);
            registry.dispatch(job("notification.reminder.catch-up",
                    "{\"activityId\":1,\"userId\":2,\"rule\":null}"), mock(JobExecutionContext.class));
            verify(transactions).getTransaction(argThat(definition ->
                    definition.getIsolationLevel() == TransactionDefinition.ISOLATION_READ_COMMITTED));
            verify(transactions).commit(transaction);
            verifyNoInteractions(context.getBean(NotificationSource.class), context.getBean(NotificationMapper.class),
                    context.getBean(JobService.class), context.getBean(ReminderSubjectStatus.class));
            verifyNoInteractions(context.getBean(NotificationAcceptance.class));
        }
    }

    private static AsyncJob job(String type, String json) {
        var job = new AsyncJob();
        job.setJobType(type);
        job.setSchemaVersion(1);
        job.setPayload(json);
        return job;
    }

    private static <T> void stub(AnnotationConfigApplicationContext context, Class<T> type) {
        context.registerBean(type, () -> mock(type));
    }
}
