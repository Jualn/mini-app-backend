package cn.jualn.miniapp.module.notify.service.creation;

import cn.jualn.miniapp.common.constant.RedisKeyConstant;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.article.service.read.ArticleVisibility;
import cn.jualn.miniapp.module.comment.service.access.CommentSubjectVisibility;
import cn.jualn.miniapp.module.notify.api.NotificationCreator.Outcome;
import cn.jualn.miniapp.module.notify.api.ReminderPlanView;
import cn.jualn.miniapp.module.notify.service.reminder.ReminderOccurrence;
import cn.jualn.miniapp.module.notify.entity.Notification;
import cn.jualn.miniapp.module.notify.entity.NotificationSourceReceipt;
import cn.jualn.miniapp.module.notify.mapper.NotificationMapper;
import cn.jualn.miniapp.module.notify.mapper.NotificationPreferenceMapper;
import cn.jualn.miniapp.module.notify.model.NotifyType;
import cn.jualn.miniapp.module.notify.payload.NotifyPayload;
import cn.jualn.miniapp.module.notify.service.delivery.NotificationDeliveryService;
import cn.jualn.miniapp.module.subject.mapper.SubjectExistenceMapper;
import cn.jualn.miniapp.module.subject.service.SubjectExistenceService;
import cn.jualn.miniapp.module.user.service.recipient.UserNotificationIdentityService;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Real Spring transaction advice; JDBC, Redis, persistence and delivery are explicit doubles. */
class NotificationTargetDecisionTest {
    private final RedisService hints = mock(RedisService.class);
    private final SubjectExistenceMapper projection = mock(SubjectExistenceMapper.class);
    private final SubjectExistenceService subjects = new SubjectExistenceService(hints, projection,
            mock(CommentSubjectVisibility.class), mock(ArticleVisibility.class));
    private final NotificationMapper notifications = mock(NotificationMapper.class);
    private final NotificationDeliveryService delivery = mock(NotificationDeliveryService.class);
    private final Connection connection = mock(Connection.class);
    private TransactionTemplate tx;
    private NotificationAcceptance creation;

    @BeforeEach void setUp() throws SQLException {
        var data = mock(DataSource.class);
        when(data.getConnection()).thenReturn(connection);
        when(connection.getAutoCommit()).thenReturn(true);
        var manager = new DataSourceTransactionManager(data);
        tx = new TransactionTemplate(manager);
        var service = new NotificationCreationService(notifications, new SimpleMeterRegistry(), delivery,
                mock(RedisService.class), subjects, new ObjectMapper().findAndRegisterModules(),
                mock(NotificationPreferenceMapper.class), mock(UserNotificationIdentityService.class), List.of());
        var proxy = new ProxyFactory(service);
        proxy.addAdvice(new TransactionInterceptor(manager, new AnnotationTransactionAttributeSource()));
        creation = (NotificationAcceptance) proxy.getProxy();
        doAnswer(call -> {
            Notification row = call.getArgument(0);
            row.setId(100L + row.getUserId());
            return 1;
        }).when(notifications).insert(any(Notification.class));
    }

    @Test void oldNegativeCannotSkipCreationAndProjectionFailureCannotBecomeSkipped() throws SQLException {
        when(hints.getString(anyString())).thenReturn(RedisService.NULL_VALUE);
        when(hints.isNullPlaceholder(RedisService.NULL_VALUE)).thenReturn(true);
        var unavailable = new IllegalStateException("synthetic database failure");
        when(projection.exists(TargetType.ACTIVITY.getCode(), 7L)).thenReturn(true).thenThrow(unavailable);
        assertEquals(Outcome.CREATED, creation.create(event(TargetType.ACTIVITY, 2L)).outcome());
        assertSame(unavailable, assertThrows(IllegalStateException.class,
                () -> creation.create(event(TargetType.ACTIVITY, 3L))));
        verify(connection).commit();
        verify(connection).rollback();
        verify(notifications).insert(any(Notification.class));
        verifyNoInteractions(hints);
    }

    @Test void latePositiveAfterDeleteIsOnlyAHintAndCannotAuthorizeANewNotification() {
        String key = RedisKeyConstant.targetExists("activity", 7L);
        // A reader captured the previous value; deletion has committed and invalidated it before refill.
        when(projection.exists(TargetType.ACTIVITY.getCode(), 7L)).thenAnswer(call -> {
            hints.delete(key);
            return true;
        }).thenReturn(false);
        when(hints.getString(key)).thenReturn(null, "1");
        assertTrue(subjects.exists(TargetType.ACTIVITY, 7L));
        var order = inOrder(hints);
        order.verify(hints).delete(key);
        order.verify(hints).set(key, "1", RedisKeyConstant.TARGET_EXIST_TTL);
        assertEquals(Outcome.SKIPPED, creation.create(event(TargetType.ACTIVITY, 2L)).outcome());
        verify(projection, times(2)).exists(TargetType.ACTIVITY.getCode(), 7L);
        verify(hints).getString(key);
        verify(notifications, never()).insert(any(Notification.class));
        verifyNoInteractions(delivery);
    }

    @Test void fanOutReadsOncePerEventPerBatchAndKeepsDifferentTypesAndTransactionsSeparate() {
        var batch = List.of(event(TargetType.ACTIVITY, 2L), event(TargetType.ACTIVITY, 3L),
                event(TargetType.EXAM, 4L), event(TargetType.EXAM, 5L));
        assertThrows(IllegalTransactionStateException.class, () -> creation.acceptBatch(batch));
        when(projection.exists(TargetType.ACTIVITY.getCode(), 7L)).thenReturn(true, false);
        when(projection.exists(TargetType.EXAM.getCode(), 7L)).thenReturn(false);
        tx.executeWithoutResult(status -> creation.acceptBatch(batch));
        tx.executeWithoutResult(status -> creation.acceptBatch(List.of(event(TargetType.ACTIVITY, 6L))));
        verify(projection, times(2)).exists(TargetType.ACTIVITY.getCode(), 7L);
        verify(projection).exists(TargetType.EXAM.getCode(), 7L);
        var rows = org.mockito.ArgumentCaptor.forClass(Notification.class);
        verify(notifications, times(2)).insert(rows.capture());
        assertEquals(List.of(2L, 3L), rows.getAllValues().stream().map(Notification::getUserId).toList());
        verifyNoInteractions(hints);
    }

    @Test void committedReceiptReplaysWithoutRequiringTheTargetOrSchedulingAgain() {
        var payload = event(TargetType.ACTIVITY, 2L);
        var receipt = new NotificationSourceReceipt();
        receipt.setIdentityDigest(NotificationReceiptIdentity.identity(payload));
        receipt.setNotificationId(301L);
        when(notifications.lockSource(NotificationReceiptIdentity.digest(payload.getSourceKey()))).thenReturn(receipt);
        var result = creation.create(payload);
        assertEquals(Outcome.DUPLICATE, result.outcome());
        assertEquals(301L, result.notificationId());
        tx.executeWithoutResult(status -> creation.acceptBatch(List.of(payload)));
        verify(notifications, never()).insert(any(Notification.class));
        verifyNoInteractions(projection, hints, delivery);
    }

    @Test void onlyCompletedMatchingActivityOccurrencesMayReuseFrozenContentAcrossPlans() {
        var plan = ReminderPlanView.builder().id(51L).status(3).sourceType(1).sourceId(7L)
                .notifyType(NotifyType.ACTIVITY_START_REMINDER.getCode())
                .subjectStartsAt(java.time.LocalDateTime.of(2030,1,2,3,4)).build();
        var reminder = NotifyPayload.builder().receiverId(2L).targetType(TargetType.ACTIVITY).targetId(7L)
                .type(NotifyType.ACTIVITY_START_REMINDER).title("updated presentation")
                .sourceKey(ReminderOccurrence.sourceKey(plan, 2L)).businessTime(plan.getSubjectStartsAt())
                .reminderPlanId(plan.getId()).build();
        var receipt = new NotificationSourceReceipt();
        receipt.setSourceDigest(NotificationReceiptIdentity.digest(reminder.getSourceKey()));
        receipt.setIdentityDigest(NotificationReceiptIdentity.identity(reminder));
        receipt.setContentDigest(NotificationReceiptIdentity.digest("original frozen content"));
        receipt.setNotificationId(301L);
        receipt.setDisposedAt(java.time.LocalDateTime.of(2031,1,2,3,4));
        when(notifications.lockSource(receipt.getSourceDigest())).thenReturn(null, receipt);
        assertThrows(IllegalStateException.class, () -> tx.executeWithoutResult(status -> creation.acceptActivityReminders(List.of(reminder), plan)));
        assertThrows(IllegalTransactionStateException.class, () -> creation.acceptActivityReminders(List.of(reminder), plan));
        tx.executeWithoutResult(status -> creation.acceptActivityReminders(List.of(reminder), plan));
        assertThrows(IllegalStateException.class, () -> creation.create(reminder));
        assertThrows(IllegalStateException.class, () -> tx.executeWithoutResult(status -> creation.acceptBatch(List.of(reminder))));
        receipt.setNotificationId(0L);
        assertThrows(IllegalStateException.class, () -> tx.executeWithoutResult(status -> creation.acceptActivityReminders(List.of(reminder), plan)));
        receipt.setNotificationId(301L);
        receipt.setIdentityDigest(NotificationReceiptIdentity.identity(event(TargetType.ACTIVITY, 3L)));
        assertThrows(IllegalStateException.class, () -> tx.executeWithoutResult(status -> creation.acceptActivityReminders(List.of(reminder), plan)));
        var forged = NotifyPayload.builder().receiverId(3L).targetType(TargetType.ACTIVITY).targetId(7L)
                .type(NotifyType.ACTIVITY_START_REMINDER).sourceKey(reminder.getSourceKey())
                .businessTime(plan.getSubjectStartsAt()).reminderPlanId(plan.getId()).build();
        assertThrows(IllegalArgumentException.class, () -> tx.executeWithoutResult(status -> creation.acceptActivityReminders(List.of(forged), plan)));
        verify(notifications, never()).insert(any(Notification.class));
        verifyNoInteractions(projection, hints, delivery);
    }

    private NotifyPayload event(TargetType type, long userId) {
        return NotifyPayload.builder().receiverId(userId).targetType(type).targetId(7L)
                .type(type == TargetType.ACTIVITY ? NotifyType.ACTIVITY_TIME_CHANGED : NotifyType.PUBLIC_EVENT_TIME_CHANGED)
                .title("时间变更").content("时间已更新").sourceKey(type + ":7:changed:" + userId).build();
    }
}
