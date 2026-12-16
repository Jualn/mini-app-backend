package cn.jualn.miniapp.module.notify.service;

import cn.jualn.miniapp.module.notify.api.NotificationSource;
import cn.jualn.miniapp.module.notify.api.NotifyService;
import cn.jualn.miniapp.module.notify.service.creation.NotificationAcceptance;

import cn.jualn.miniapp.infrastructure.async.job.AsyncJob;
import cn.jualn.miniapp.infrastructure.async.job.JobExecutionContext;
import cn.jualn.miniapp.infrastructure.async.job.JobHandlerRegistry;
import cn.jualn.miniapp.infrastructure.async.job.JobOwnershipLostException;
import cn.jualn.miniapp.infrastructure.async.job.JobService;
import cn.jualn.miniapp.infrastructure.async.job.JobYieldException;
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
import com.fasterxml.jackson.core.JsonProcessingException;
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

import static org.junit.jupiter.api.Assertions.assertThrows;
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
            var registry = new JobHandlerRegistry(new ObjectMapper(),
                    List.of(context.getBean(ActivityBusinessNotificationJobHandler.class)));
            var owner = mock(JobExecutionContext.class);
            registry.dispatch(historicalActivityJob(), owner);
            registry.dispatch(historicalActivityJob(), owner);
            verify(owner, times(2)).prepareBatch();
            verify(owner, times(2)).requireOwnership();
            verify(transactions, times(3)).commit(transaction);
            verifyNoInteractions(context.getBean(NotificationSource.class), context.getBean(NotificationMapper.class),
                    context.getBean(JobService.class), context.getBean(ReminderSubjectStatus.class));
            verifyNoInteractions(context.getBean(NotificationAcceptance.class));
        }
    }

    @Test
    void historicalJobNeverSwallowsDecoderBudgetOrOwnershipFailures() throws Exception {
        var manager = mock(PlatformTransactionManager.class);
        var handler = new ActivityBusinessNotificationJobHandler(new TransactionTemplate(manager));
        var registry = new JobHandlerRegistry(new ObjectMapper(), List.of(handler));
        var job = historicalActivityJob();
        registry.dispatch(job); // Compatibility dispatch still decodes the original schema.
        var stringId = historicalActivityJob();
        stringId.setPayload("{\"activityId\":\"8\",\"eventKey\":\"cancel:v2\",\"title\":\"活动已取消\",\"content\":\"原活动地点\"}");
        registry.dispatch(stringId);
        var malformed = historicalActivityJob();
        var expired = mock(JobExecutionContext.class);
        for (String invalid : List.of("{", "{\"activityId\":\"not-a-number\"}")) {
            malformed.setPayload(invalid);
            assertThrows(JsonProcessingException.class, () -> registry.dispatch(malformed, expired));
        }
        malformed.setPayload("null");
        assertThrows(NullPointerException.class, () -> registry.dispatch(malformed, expired));
        verifyNoInteractions(expired);
        doThrow(new JobYieldException("budget exhausted")).when(expired).prepareBatch();
        assertThrows(JobYieldException.class, () -> registry.dispatch(job, expired));
        verify(expired, never()).requireOwnership();
        verifyNoInteractions(manager);

        var stale = mock(JobExecutionContext.class);
        var transaction = new SimpleTransactionStatus();
        when(manager.getTransaction(any())).thenReturn(transaction);
        doThrow(new JobOwnershipLostException("stale owner")).when(stale).requireOwnership();
        assertThrows(JobOwnershipLostException.class, () -> registry.dispatch(job, stale));
        verify(manager).rollback(transaction);
        verify(manager, never()).commit(any());
    }

    private static AsyncJob historicalActivityJob() {
        var job = new AsyncJob();
        job.setJobType("activity.business-notification.fanout");
        job.setSchemaVersion(1);
        job.setPayload("""
                {"activityId":8,"eventKey":"cancel:v2","title":"活动已取消","content":"原活动地点"}
                """);
        return job;
    }

    private static <T> void stub(AnnotationConfigApplicationContext context, Class<T> type) {
        context.registerBean(type, () -> mock(type));
    }
}
