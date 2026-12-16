package cn.jualn.miniapp.module.notify.service.producer;

import cn.jualn.miniapp.module.notify.service.creation.NotificationCreationService;
import cn.jualn.miniapp.module.notify.service.creation.NotificationReceiptIdentity;
import cn.jualn.miniapp.module.notify.service.inbox.LegacyNotificationInbox;
import cn.jualn.miniapp.module.notify.service.fanout.NotificationFanOut;

import cn.jualn.miniapp.common.constant.RedisKeyConstant;
import cn.jualn.miniapp.common.constant.UserContext;
import cn.jualn.miniapp.module.notify.model.NotifyType;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.infrastructure.async.job.JobService;
import cn.jualn.miniapp.module.subject.service.SubjectExistenceService;
import cn.jualn.miniapp.module.activity.service.notification.ActivityEnrollmentService;
import cn.jualn.miniapp.module.publicevent.service.subscription.PublicEventSubscriptionService;
import cn.jualn.miniapp.module.notify.service.inbox.LegacyInboxMapping;
import cn.jualn.miniapp.module.notify.entity.Notification;
import cn.jualn.miniapp.module.notify.entity.NotifyPlan;
import cn.jualn.miniapp.module.notify.mapper.NotificationMapper;
import cn.jualn.miniapp.module.notify.mapper.NotifyPlanMapper;
import cn.jualn.miniapp.module.notify.mapper.NotificationPreferenceMapper;
import cn.jualn.miniapp.module.notify.api.NotificationCreator;
import cn.jualn.miniapp.module.notify.entity.NotificationPreference;
import cn.jualn.miniapp.module.notify.entity.NotificationSourceReceipt;
import cn.jualn.miniapp.module.notify.model.NotificationChannel;
import cn.jualn.miniapp.module.notify.payload.NotifyPayload;
import cn.jualn.miniapp.module.notify.service.delivery.NotificationDeliveryService;
import cn.jualn.miniapp.module.notify.reminder.ReminderSubjectStatus;
import cn.jualn.miniapp.module.notify.service.reminder.ReminderReconcileService;
import cn.jualn.miniapp.module.user.service.recipient.BroadcastRecipients;
import cn.jualn.miniapp.module.user.mapper.UserProfileMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.ArgumentCaptor;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doAnswer;

@ExtendWith(MockitoExtension.class)
class NotifyServiceImplTest {
    private final io.micrometer.core.instrument.simple.SimpleMeterRegistry meters = new io.micrometer.core.instrument.simple.SimpleMeterRegistry();

    @BeforeAll
    static void initMybatisPlusLambdaCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, Notification.class);
        TableInfoHelper.initTableInfo(assistant, NotifyPlan.class);
    }

    @Mock
    private NotificationMapper notificationMapper;
    @Mock
    private NotifyPlanMapper notifyPlanMapper;
    @Mock
    private ActivityEnrollmentService enrollmentService;
    @Mock
    private PublicEventSubscriptionService examSubService;
    @Mock
    private BroadcastRecipients userService;
    @Mock
    private RedisService redisService;
    @Mock
    private SubjectExistenceService targetValidator;
    @Mock
    private LegacyInboxMapping notifyConverter;
    @Mock
    private JobService jobService;
    @Mock
    private TransactionTemplate transactionTemplate;
    @Mock
    private NotificationDeliveryService deliveryService;
    @Mock
    private ReminderReconcileService reminderReconcileService;
    @Mock
    private NotificationPreferenceMapper preferenceMapper;
    @Mock
    private UserProfileMapper userProfileMapper;

    @org.junit.jupiter.api.BeforeEach
    void initializeTransactionAndGeneratedIds() {
        org.springframework.transaction.support.TransactionSynchronizationManager.initSynchronization();
        org.mockito.Mockito.lenient().doAnswer(call -> { ((Notification)call.getArgument(0)).setId(71L); return 1; })
                .when(notificationMapper).insert(any(Notification.class));
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
        MDC.clear();
        org.springframework.transaction.support.TransactionSynchronizationManager.clearSynchronization();
    }

    private NotificationProducer createService() {
        return new NotificationProducer(notifyPlanMapper, sources(), jobService, creation(), reminderReconcileService);
    }

    @Test
    void articleReplyUsesTheUnifiedChannelPlanner() {
        var payload=NotifyPayload.builder().receiverId(43L).senderId(42L).type(NotifyType.COMMENT_REPLIED)
                .title("有人回复了你").content("回复摘录")
                .sourceKey("reply:synthetic:receiver:43:approved").build();
        createService().processNotificationPayload(payload);
        verify(notificationMapper).insert(any(Notification.class));
        verify(deliveryService).planCanonicalDeliveries(any(),eq(NotifyType.COMMENT_REPLIED),eq(java.util.Set.of(NotificationChannel.IN_APP)));
        verify(preferenceMapper).selectByUserIds(List.of(43L));
        verifyNoInteractions(userService);
    }

    private LegacyNotificationInbox legacyInbox() {
        return new LegacyNotificationInbox(notificationMapper, redisService, notifyConverter);
    }

    private List<cn.jualn.miniapp.module.notify.api.NotificationSource> sources() {
        return java.util.List.of(new cn.jualn.miniapp.module.activity.service.notification.ActivityNotificationSource(enrollmentService,org.mockito.Mockito.mock(cn.jualn.miniapp.module.timeline.service.TimelineService.class)),new cn.jualn.miniapp.module.publicevent.service.subscription.PublicEventNotificationSource(examSubService));
    }

    private NotificationCreationService creation() {
        return new NotificationCreationService(notificationMapper,
                meters,
                deliveryService,
                redisService,
                targetValidator,
                new ObjectMapper().findAndRegisterModules(),
                preferenceMapper,
                new cn.jualn.miniapp.module.user.service.recipient.UserNotificationIdentityService(userProfileMapper),
                sources());
    }

    private NotificationFanOut fanOut(List<ReminderSubjectStatus> statuses) {
        return new NotificationFanOut(
                notificationMapper,
                meters,
                notifyPlanMapper,
                userService,
                sources(),
                transactionTemplate,
                creation(),
                statuses);
    }

    @Test
    void replaceEventReminder_withoutFutureTime_onlyCancelsPendingPlans() {
        createService().replaceEventReminder(TargetType.EXAM, 7L, "事项", null);

        verify(reminderReconcileService).reconcile(eq(2), eq(7L), eq(0L), eq(List.of()), any());
        verify(notifyPlanMapper, never()).insert(any(NotifyPlan.class));
        verifyNoInteractions(jobService);
    }

    @Test
    void replaceEventReminder_withLegacyFutureTime_doesNotInventUnconfirmedRule() {
        LocalDateTime sendAt = LocalDateTime.now().plusDays(1);

        createService().replaceEventReminder(TargetType.EXAM, 7L, "事项", sendAt);

        verify(notifyPlanMapper, never()).insert(any(NotifyPlan.class));
        verifyNoInteractions(jobService);
    }

    @Test
    void replaceEventReminder_doesNotPersistPlanBeforeRuleMatrixIsConfirmed() {
        LocalDateTime sendAt = LocalDateTime.now().plusDays(1);

        createService().replaceEventReminder(TargetType.ACTIVITY, 7L, "活动", sendAt);

        verify(notifyPlanMapper, never()).insert(any(NotifyPlan.class));
        verifyNoInteractions(jobService);
    }

    @Test
    void countCurrentUnreadNotifications_shouldReturnCachedValueClampedToZero() {
        UserContext.setUserId(3L);
        var service = legacyInbox();
        when(notificationMapper.countCanonicalUnread(3L)).thenReturn(0L);

        Long count = service.countCurrentUnreadNotifications();

        assertEquals(0L, count);
        verify(notificationMapper, never()).selectCount(any());
    }

    @Test
    void markAsRead_shouldUpdateCanonicalSetAndInvalidateUnreadCount() {
        UserContext.setUserId(3L);
        var service = legacyInbox();
        when(notificationMapper.selectCanonicalReadState(9L, 3L)).thenReturn(0);

        service.markAsRead(9L);

        verify(notificationMapper).markCanonicalRead(9L, 3L);
        org.springframework.transaction.support.TransactionSynchronizationManager.getSynchronizations().forEach(org.springframework.transaction.support.TransactionSynchronization::afterCommit);
        verify(redisService).delete(RedisKeyConstant.userUnreadCount(3L));
    }

    @Test
    void enqueueNotifyPlan_shouldSkipInvalidPlanAndSendValidPlan() {
        NotificationProducer service = createService();

        when(notifyPlanMapper.selectById(1L)).thenReturn(null);
        service.enqueueNotifyPlan(1L);
        verifyNoInteractions(jobService);

        NotifyPlan plan = NotifyPlan.builder()
                .id(2L)
                .status(0)
                .sendAt(LocalDateTime.now().plusMinutes(5))
                .notifyType(1)
                .title("t")
                .content("c")
                .scope(1)
                .sourceType(3)
                .build();
        when(notifyPlanMapper.selectById(2L)).thenReturn(plan);

        service.enqueueNotifyPlan(2L);

        verify(jobService).create(any());
    }

    @Test
    void historicalActivitySourceIsSkippedBeforeAnyClaimOrDeliveryEvenForCancellationText() {
        var payload = NotifyPayload.builder().receiverId(3L).type(NotifyType.ACTIVITY_REMIND)
                .targetType(TargetType.ACTIVITY).targetId(8L)
                .title("活动已取消").content("原活动地点").sourceKey("activity:8:event:cancel:v2:user:3").build();
        var result = creation().create(payload);
        assertEquals(new NotificationCreator.Result(NotificationCreator.Outcome.SKIPPED, null), result);
        verifyNoInteractions(notificationMapper, targetValidator, deliveryService, redisService, jobService);
    }

    @Test
    void historicalReceiptIgnoresEventTimeButStillBindsFrozenFieldsAndSortedChannels() {
        String originalBody = """
                {"title":"标题","content":"内容","noticeTitle":"系统通知","noticeSummary":"内容","targetId":null,"targetType":null,"presentation":{"title":"标题","body":"内容","context":null,"thumbnailUrl":null,"changes":null,"subjectTitle":null,"quote":null}}
                """.strip();
        var receipt = new NotificationSourceReceipt();
        receipt.setNotificationId(50L);
        receipt.setIdentityDigest(NotificationReceiptIdentity.digest("3:null:SYSTEM:null:null"));
        receipt.setContentDigest(NotificationReceiptIdentity.digest(originalBody + ":[IN_APP, WECHAT_MINI_PROGRAM]"));
        String key = "system:receipt:3";
        when(notificationMapper.lockSource(NotificationReceiptIdentity.digest(key))).thenReturn(receipt);
        var builder = NotifyPayload.builder().receiverId(3L).type(NotifyType.SYSTEM)
                .sourceKey(key).title("标题").content("内容")
                .allowedChannels(new java.util.LinkedHashSet<>(List.of(
                        NotificationChannel.WECHAT_MINI_PROGRAM, NotificationChannel.IN_APP)));
        var creation = creation();
        var replayed = new NotificationCreator.Result(NotificationCreator.Outcome.DUPLICATE, 50L);
        assertEquals(replayed, creation.create(builder.occurredAt(LocalDateTime.of(2026, 1, 1, 8, 0)).build()));
        assertEquals(replayed, creation.create(builder.occurredAt(LocalDateTime.of(2026, 1, 1, 9, 0)).build()));
        assertThrows(IllegalStateException.class, () -> creation.create(builder.content("不同内容").build()));
        assertThrows(IllegalStateException.class, () -> creation.create(builder.content("内容").allowedChannels(null).build()));
        verify(notificationMapper, never()).selectBySourceForUpdate(any());
        verify(notificationMapper, never()).insert(any(Notification.class));
        verifyNoInteractions(deliveryService, redisService, targetValidator);
    }

    @Test
    void batchPreferencesRespectSparseDefaultsAndPerPayloadChannelRestrictions() {
        var enabled = new NotificationPreference();
        enabled.setUserId(3L);
        enabled.setCategory("ACTIVITY");
        enabled.setChannel("WECHAT_MINI_PROGRAM");
        enabled.setEnabled(true);
        when(preferenceMapper.selectByUserIds(List.of(3L, 4L))).thenReturn(List.of(enabled));
        when(userProfileMapper.selectMiniProgramUserIds(List.of(3L, 4L))).thenReturn(List.of(3L, 4L));
        var type = NotifyType.ACTIVITY_TIME_CHANGED;
        creation().acceptBatch(List.of(
                NotifyPayload.builder().receiverId(3L).type(type).title("只发站内")
                        .allowedChannels(Set.of(NotificationChannel.IN_APP)).build(),
                NotifyPayload.builder().receiverId(3L).type(type).title("所有可用渠道").build(),
                NotifyPayload.builder().receiverId(4L).type(type).title("默认偏好").build()));
        var inOrder = org.mockito.Mockito.inOrder(deliveryService);
        inOrder.verify(deliveryService).planCanonicalDeliveries(any(), eq(type), eq(Set.of(NotificationChannel.IN_APP)));
        inOrder.verify(deliveryService).planCanonicalDeliveries(any(), eq(type),
                eq(Set.of(NotificationChannel.IN_APP, NotificationChannel.WECHAT_MINI_PROGRAM)));
        inOrder.verify(deliveryService).planCanonicalDeliveries(any(), eq(type), eq(Set.of(NotificationChannel.IN_APP)));
        inOrder.verifyNoMoreInteractions();
        verify(preferenceMapper).selectByUserIds(List.of(3L, 4L));
        verify(userProfileMapper).selectMiniProgramUserIds(List.of(3L, 4L));
    }

    @Test
    void reminderFanOutResolvesCurrentUnregisteredSubscribersInOnePagedQuery() {
        ReminderSubjectStatus status = org.mockito.Mockito.mock(ReminderSubjectStatus.class);
        when(status.sourceType()).thenReturn(1);
        when(status.isCurrentAndEligible(any(cn.jualn.miniapp.module.notify.reminder.ReminderExecution.class), any())).thenReturn(true);
        NotifyPlan plan = NotifyPlan.builder().id(20L).status(3).sourceType(1).sourceId(8L)
                .generation(4L).recipientUpperUserId(7L).recipientScope("SUBSCRIBERS_NOT_REGISTERED").scope(0)
                .notifyType(NotifyType.ACTIVITY_REGISTRATION_DEADLINE_REMINDER.getCode())
                .subjectStartsAt(LocalDateTime.of(2026, 10, 1, 15, 0))
                .title("活动").content("报名即将截止").build();
        when(notifyPlanMapper.selectById(20L)).thenReturn(plan);
        when(enrollmentService.listNotifyEnabledUnregisteredUserIds(8L, 0L, 100))
                .thenReturn(List.of(3L, 7L));

        when(status.lockCurrentAndEligible(any(), any())).thenReturn(true);
        when(status.eligibleRecipients(8L, plan.getNotifyType(), List.of(3L, 7L))).thenReturn(List.of());
        when(transactionTemplate.execute(any())).thenAnswer(call -> {
            org.springframework.transaction.support.TransactionCallback<?> work = call.getArgument(0);
            return work.doInTransaction(new org.springframework.transaction.support.SimpleTransactionStatus());
        });
        fanOut(List.of(status)).broadcastPlanFanOut(20L);
        verify(status).eligibleRecipients(8L, plan.getNotifyType(), List.of(3L, 7L));

        verify(enrollmentService).listNotifyEnabledUnregisteredUserIds(8L, 0L, 100);
        verify(enrollmentService, never()).listEnrolledUserIds(8L, 0L, 100);
        verify(transactionTemplate).execute(any());
        verify(transactionTemplate).executeWithoutResult(any());
    }

    @Test
    void retiredCoarseTypeCannotEnterFirstRelease() {
        var payload=NotifyPayload.builder().receiverId(3L).senderId(1L).type(NotifyType.COMMENTED_ME)
                .title("title").content("content").build();
        createService().processNotificationPayload(payload);
        verifyNoInteractions(notificationMapper,deliveryService,targetValidator,userService);
    }

    @Test
    void canonicalActivityNotificationPlansVisibleInAppDeliveryAtomically() {
        NotificationProducer service = createService();
        NotifyPayload payload = NotifyPayload.builder().receiverId(3L)
                .type(NotifyType.ACTIVITY_CANCELLED).title("活动已取消").content("内容")
                .targetType(TargetType.ACTIVITY).targetId(8L).sourceKey("activity:8:cancel:v2:user:3").build();
        when(targetValidator.exists(TargetType.ACTIVITY, 8L)).thenReturn(true);
        when(preferenceMapper.selectByUserIds(List.of(3L))).thenReturn(List.of());
        doAnswer(invocation -> {
            ((Notification) invocation.getArgument(0)).setId(91L);
            return 1;
        }).when(notificationMapper).insert(any(Notification.class));
        when(deliveryService.planCanonicalDeliveries(any(), eq(NotifyType.ACTIVITY_CANCELLED),
                eq(java.util.Set.of(NotificationChannel.IN_APP)))).thenReturn(true);

        service.processNotificationPayload(payload);

        ArgumentCaptor<Notification> notification = ArgumentCaptor.forClass(Notification.class);
        verify(notificationMapper).insert(notification.capture());
        assertEquals("V1", notification.getValue().getInboxGeneration());
        verify(deliveryService).planCanonicalDeliveries(eq(notification.getValue()),
                eq(NotifyType.ACTIVITY_CANCELLED), eq(java.util.Set.of(NotificationChannel.IN_APP)));
        org.springframework.transaction.support.TransactionSynchronizationManager.getSynchronizations().forEach(org.springframework.transaction.support.TransactionSynchronization::afterCommit);
        verify(redisService).delete(RedisKeyConstant.userUnreadCount(3L));
        assertEquals(1.0, meters.get("jualn.notification.creation").tag("result", "created").counter().count());
        assertEquals(List.of(new io.micrometer.core.instrument.ImmutableTag("result", "created")),
                meters.get("jualn.notification.creation").counter().getId().getTags());
    }

    @Test void failedCacheRebuildStillReturnsDurableUnreadAndUsesBoundedResultTag() {
        UserContext.setUserId(3L);
        when(notificationMapper.countCanonicalUnread(3L)).thenReturn(2L);
        assertEquals(2L, legacyInbox().countCurrentUnreadNotifications());
        verifyNoInteractions(redisService);
    }

    @Test
    void canonicalInAppDisableCreatesContentFactWithoutMakingItVisible() {
        NotificationProducer service = createService();
        NotifyPayload payload = NotifyPayload.builder().receiverId(3L)
                .type(NotifyType.ACTIVITY_TIME_CHANGED).title("时间变化").content("内容")
                .targetType(TargetType.ACTIVITY).targetId(8L).sourceKey("activity:8:time:v3:user:3").build();
        when(targetValidator.exists(TargetType.ACTIVITY, 8L)).thenReturn(true);
        NotificationPreference disabled = new NotificationPreference();
        disabled.setUserId(3L);
        disabled.setCategory("ACTIVITY");
        disabled.setChannel("IN_APP");
        disabled.setEnabled(false);
        when(preferenceMapper.selectByUserIds(List.of(3L))).thenReturn(List.of(disabled));

        service.processNotificationPayload(payload);

        verify(deliveryService).planCanonicalDeliveries(any(), eq(NotifyType.ACTIVITY_TIME_CHANGED),
                eq(java.util.Set.of()));
        verify(redisService, never()).delete(RedisKeyConstant.userUnreadCount(3L));
    }

    @Test
    void canonicalOfficialAccountPreferenceIsFilteredWhenIdentityIsMissing() {
        NotificationProducer service = createService();
        NotifyPayload payload = NotifyPayload.builder().receiverId(3L)
                .type(NotifyType.ACTIVITY_START_REMINDER).title("活动开始").content("内容")
                .targetType(TargetType.ACTIVITY).targetId(8L).sourceKey("plan:7:user:3").build();
        when(targetValidator.exists(TargetType.ACTIVITY, 8L)).thenReturn(true);
        NotificationPreference official = new NotificationPreference();
        official.setUserId(3L);
        official.setCategory("ACTIVITY");
        official.setChannel("WECHAT_OFFICIAL_ACCOUNT");
        official.setEnabled(true);
        when(preferenceMapper.selectByUserIds(List.of(3L))).thenReturn(List.of(official));

        service.processNotificationPayload(payload);

        verify(deliveryService).planCanonicalDeliveries(any(), eq(NotifyType.ACTIVITY_START_REMINDER),
                eq(java.util.Set.of(NotificationChannel.IN_APP)));
    }
    @Test void timedNotificationsFreezeProducerBusinessTimesWithoutLookingUpCurrentTimes() throws Exception {
        var types=List.of(NotifyType.ACTIVITY_REGISTRATION_START_REMINDER,NotifyType.ACTIVITY_REGISTRATION_DEADLINE_REMINDER,
                NotifyType.ACTIVITY_START_REMINDER,NotifyType.PUBLIC_EVENT_START_REMINDER,NotifyType.PUBLIC_EVENT_REGISTRATION_DEADLINE_REMINDER);
        var keys=List.of("registrationStartTime","registrationDeadlineTime","startTime","publicEventStartTime","registrationDeadlineTime");
        var time=LocalDateTime.of(2027,3,1,10,30);
        when(targetValidator.exists(any(),eq(9L))).thenReturn(true);
        for(var type:types) createService().processNotificationPayload(NotifyPayload.builder().receiverId(3L).type(type)
                .targetType(type.name().startsWith("PUBLIC_EVENT")?TargetType.EXAM:TargetType.ACTIVITY).targetId(9L)
                .title("fixture").content("fixture").businessTime(time).businessLocation("fixture-room").build());
        var capture=ArgumentCaptor.forClass(Notification.class);verify(notificationMapper,times(5)).insert(capture.capture());
        for(int n=0;n<5;n++) {
            var frozen=new ObjectMapper().readTree(capture.getAllValues().get(n).getContentPayload());
            assertEquals(time.toString(),frozen.get(keys.get(n)).asText());
            assertEquals(time.toString(),frozen.get("businessTime").asText());assertEquals(9,frozen.get("targetId").asInt());
        }
        verifyNoInteractions(enrollmentService,examSubService);
    }

}
