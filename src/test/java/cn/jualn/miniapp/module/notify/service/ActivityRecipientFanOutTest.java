package cn.jualn.miniapp.module.notify.service;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.infrastructure.async.job.JobExecutionContext;
import cn.jualn.miniapp.module.activity.api.ActivityVisibility;
import cn.jualn.miniapp.module.activity.entity.Activity;
import cn.jualn.miniapp.module.activity.mapper.ActivityEnrollmentMapper;
import cn.jualn.miniapp.module.activity.mapper.ActivityMapper;
import cn.jualn.miniapp.module.activity.service.notification.ActivityEnrollmentService;
import cn.jualn.miniapp.module.activity.service.notification.ActivityNotificationSource;
import cn.jualn.miniapp.module.activity.service.notification.ActivityReminderSubjectStatus;
import cn.jualn.miniapp.module.notify.async.BusinessNotificationJobPayload;
import cn.jualn.miniapp.module.notify.async.ReminderCatchUpPayload;
import cn.jualn.miniapp.module.notify.entity.NotifyPlan;
import cn.jualn.miniapp.module.notify.mapper.NotificationMapper;
import cn.jualn.miniapp.module.notify.mapper.NotifyPlanMapper;
import cn.jualn.miniapp.module.notify.model.NotifyType;
import cn.jualn.miniapp.module.notify.payload.NotifyPayload;
import cn.jualn.miniapp.module.notify.reminder.ReminderSpec;
import cn.jualn.miniapp.module.notify.service.creation.NotificationAcceptance;
import cn.jualn.miniapp.module.notify.service.fanout.NotificationFanOut;
import cn.jualn.miniapp.module.notify.service.reminder.ReminderOccurrence;
import cn.jualn.miniapp.module.timeline.bo.TimelineFactBO;
import cn.jualn.miniapp.module.timeline.service.TimelineService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Real relationship dispatch, Activity owner and payload path; no claim about transaction isolation. */
class ActivityRecipientFanOutTest {
    private static final String UNION = "SUBSCRIBERS_OR_REGISTERED_USERS";
    private final LocalDateTime anchor = LocalDateTime.now(TimeConfig.BUSINESS_ZONE).plusMinutes(30).withNano(0);
    private final List<Long> first = LongStream.rangeClosed(1, 100).boxed().toList();
    private final List<Long> last = List.of(101L, 102L, 103L);
    private final ActivityVisibility visibility = mock(ActivityVisibility.class);
    private final ActivityMapper activities = mock(ActivityMapper.class);
    private final ActivityEnrollmentService enrollment = mock(ActivityEnrollmentService.class);
    private final NotifyPlanMapper plans = mock(NotifyPlanMapper.class);
    private final NotificationMapper notifications = mock(NotificationMapper.class);
    private final JobExecutionContext job = mock(JobExecutionContext.class);
    private final List<NotifyPayload> created = new ArrayList<>();
    private final Activity activity = Activity.builder().id(8L).publishStatus(1).lifecycleStatus(0).build();
    private final NotifyPlan plan = NotifyPlan.builder().id(20L).status(3).sourceType(1).sourceId(8L)
            .recipientUpperUserId(103L).recipientScope(UNION).scope(0)
            .notifyType(8).timelineId(17L).ruleKey("ACTIVITY_START_REMINDER").sendAt(anchor.minusHours(1))
            .subjectStartsAt(anchor).title("title").content("content").build();
    private NotificationFanOut fanOut;

    @BeforeEach
    void wire() {
        var tx = mock(TransactionTemplate.class);
        when(tx.execute(any())).thenAnswer(call -> {
            TransactionCallback<?> work = call.getArgument(0);
            return work.doInTransaction(new SimpleTransactionStatus());
        });
        doAnswer(call -> {
            Consumer<TransactionStatus> work = call.getArgument(0);
            work.accept(new SimpleTransactionStatus());
            return null;
        }).when(tx).executeWithoutResult(any());
        var acceptance = mock(NotificationAcceptance.class);
        doAnswer(call -> {
            List<NotifyPayload> batch = call.getArgument(0);
            created.addAll(batch);
            return null;
        }).when(acceptance).acceptBatch(anyList());
        doAnswer(call -> {
            List<NotifyPayload> batch = call.getArgument(0);
            created.addAll(batch);
            return null;
        }).when(acceptance).acceptActivityReminders(anyList(), any());
        var timeline = mock(TimelineService.class);
        when(timeline.listTimelinesByTarget(TargetType.ACTIVITY, 8L))
                .thenReturn(List.of(TimelineFactBO.builder().id(17L).nodeType("ACTIVITY_START")
                        .startPrecision(2).startTime(anchor).build()));
        when(activities.lockReminderStatus(8L)).thenReturn(activity);
        when(activities.selectReminderStatus(8L)).thenReturn(activity);
        when(plans.selectById(20L)).thenReturn(plan);
        when(enrollment.subscriberOrRegisteredUpperBound(8L)).thenReturn(103L);
        when(enrollment.listSubscriberOrRegisteredUserIds(8L, 0, 103, 100)).thenReturn(first);
        when(enrollment.listSubscriberOrRegisteredUserIds(8L, 100, 103, 100)).thenReturn(last);
        var owner = new ActivityReminderSubjectStatus(visibility, activities, timeline, mock(ActivityEnrollmentMapper.class));
        fanOut = new NotificationFanOut(notifications, new SimpleMeterRegistry(), plans, null,
                List.of(new ActivityNotificationSource(enrollment, timeline)), tx, acceptance, List.of(owner));
    }

    @Test
    void emptyEligiblePageDoesNotEndTheScanOrCreateHistoricalLookupPerRecipient() {
        when(visibility.visibleUsers(8L, first)).thenReturn(List.of());
        when(visibility.visibleUsers(8L, last)).thenReturn(List.of(101L, 103L));
        when(notifications.selectHistoricalStartRecipients(eq(List.of(101L, 103L)), eq(TargetType.ACTIVITY.getCode()),
                eq(8L), anyString())).thenReturn(List.of(101L));
        fanOut.broadcastPlanFanOut(20L, job);
        assertEquals(List.of(103L), created.stream().map(NotifyPayload::getReceiverId).toList());
        assertEquals(ReminderOccurrence.sourceKey(plan, 103), created.get(0).getSourceKey());
        verify(notifications).selectHistoricalStartRecipients(eq(List.of(101L, 103L)), anyInt(), anyLong(), anyString());
        verifyNoMoreInteractions(notifications);
        verify(job, times(2)).prepareBatch();
        verify(job, times(3)).requireOwnership(); // two pages and the completion fence
        verify(plans).completeFanOut(20L);
    }

    @Test
    void outageIsNotACompletedOrCancelledPlanAndRecoveryRescansWithSameIdentity() {
        when(visibility.visibleUsers(8L, first)).thenReturn(List.of(3L));
        when(visibility.visibleUsers(8L, last)).thenThrow(ContractProblemException.serviceUnavailable("unavailable", null))
                .thenReturn(List.of(102L));
        assertThrows(ContractProblemException.class, () -> fanOut.broadcastPlanFanOut(20L, job));
        verify(plans, never()).completeFanOut(anyLong());
        verify(plans, never()).cancelPlan(anyLong());
        fanOut.broadcastPlanFanOut(20L, job);
        assertEquals(List.of(3L, 3L, 102L), created.stream().map(NotifyPayload::getReceiverId).toList());
        // The real receipt/unique barrier, not this fake acceptance layer, absorbs the first user's replay.
        assertEquals(created.get(0).getSourceKey(), created.get(1).getSourceKey());
        verify(plans).completeFanOut(20L);
    }

    @Test
    void catchUpRequiresBothTheCurrentRelationshipAndCurrentAudienceBeforeCreatingAPlan() {
        var rule = new ReminderSpec(plan.getRuleKey(), 17L, anchor.minusHours(1), UNION,
                NotifyType.ACTIVITY_START_REMINDER, "title", "content", anchor, null);
        var payload = new ReminderCatchUpPayload(8L, 42L, rule);
        when(enrollment.listSubscriberOrRegisteredUserIds(8L, 41, 42, 1))
                .thenReturn(List.of()).thenReturn(List.of(42L));
        fanOut.catchUpReminder(payload, job);
        verifyNoInteractions(visibility);
        when(visibility.visibleUsers(8L, List.of(42L))).thenReturn(List.of())
                .thenThrow(ContractProblemException.serviceUnavailable("unavailable", null)).thenReturn(List.of(42L));
        fanOut.catchUpReminder(payload, job);
        assertThrows(ContractProblemException.class, () -> fanOut.catchUpReminder(payload, job));
        verify(plans, never()).insert(any(NotifyPlan.class));
        assertTrue(created.isEmpty());
        fanOut.catchUpReminder(payload, job);
        assertEquals(List.of(42L), created.stream().map(NotifyPayload::getReceiverId).toList());
        assertEquals(ReminderOccurrence.sourceKey(plan, 42), created.get(0).getSourceKey());
    }

    @ParameterizedTest
    @EnumSource(value = NotifyType.class, names = {"ACTIVITY_LOCATION_CHANGED", "ACTIVITY_TIME_CHANGED"})
    void ordinaryChangeDoesNotLeakFrozenDetailsToFormerMembers(NotifyType type) {
        when(visibility.visibleUsers(8L, first)).thenReturn(List.of());
        when(visibility.visibleUsers(8L, last)).thenReturn(List.of(102L));
        fanOut.broadcastBusinessNotification(new BusinessNotificationJobPayload(TargetType.ACTIVITY.getCode(), 8L,
                "change", type.getCode(), UNION, "title", "location"), job);
        assertEquals(List.of(102L), created.stream().map(NotifyPayload::getReceiverId).toList());
        assertEquals("change:user:102", created.get(0).getSourceKey());
        verify(job, times(2)).requireOwnership();
    }

    @ParameterizedTest
    @EnumSource(value = NotifyType.class, names = {"ACTIVITY_CANCELLED", "ACTIVITY_ENDED_EARLY"})
    void exitNotificationsKeepSeparateLifecycleAndRelationshipRules(NotifyType type) {
        activity.setLifecycleStatus(type == NotifyType.ACTIVITY_CANCELLED ? 2 : 1);
        fanOut.broadcastBusinessNotification(new BusinessNotificationJobPayload(TargetType.ACTIVITY.getCode(), 8L,
                "exit", type.getCode(), UNION, "state", "state"), job);
        assertEquals(LongStream.rangeClosed(1, 103).boxed().toList(), created.stream().map(NotifyPayload::getReceiverId).toList());
    }
}
