package cn.jualn.miniapp.module.notify.service.producer;

import cn.jualn.miniapp.config.TimeConfig;
import org.springframework.transaction.annotation.Propagation;
import cn.jualn.miniapp.module.notify.model.NotificationContent;
import cn.jualn.miniapp.module.notify.service.NotificationObservation;
import cn.jualn.miniapp.module.notify.api.NotificationSource;
import cn.jualn.miniapp.module.notify.service.creation.NotificationAcceptance;

import cn.jualn.miniapp.module.notify.model.NotifyType;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.infrastructure.async.job.JobDefinition;
import cn.jualn.miniapp.common.observability.ObservabilityContext;
import cn.jualn.miniapp.infrastructure.async.job.JobService;
import cn.jualn.miniapp.module.notify.entity.NotifyPlan;
import cn.jualn.miniapp.module.notify.mapper.NotifyPlanMapper;
import cn.jualn.miniapp.module.notify.payload.NotifyPayload;
import cn.jualn.miniapp.module.notify.async.NotificationPlanJobPayload;
import cn.jualn.miniapp.module.notify.async.ActivityBusinessNotificationJobPayload;
import cn.jualn.miniapp.module.notify.async.BusinessNotificationJobPayload;
import cn.jualn.miniapp.module.notify.model.NotificationCategory;
import cn.jualn.miniapp.module.notify.api.NotifyService;
import cn.jualn.miniapp.module.notify.reminder.ReminderSpec;
import cn.jualn.miniapp.module.notify.service.reminder.ReminderReconcileService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.time.LocalDateTime;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationProducer implements NotifyService {

    private final NotifyPlanMapper notifyPlanMapper;
    private final List<NotificationSource> sources;
    private final JobService jobService;
    private final NotificationAcceptance creationService;
    private final ReminderReconcileService reminderReconcileService;

    @Transactional(rollbackFor = Exception.class)
    public void enqueueNotifyPlan(Long planId) {
        NotifyPlan plan = notifyPlanMapper.selectById(planId);
        if (plan == null) {
            log.warn("[NotificationPlanJob] 通知计划不存在，跳过创建任务，planId={}", planId);
            return;
        }
        if (plan.getStatus() == null || plan.getStatus() != 0) {
            log.debug("[NotificationPlanJob] 通知计划状态非待发送，跳过创建任务，planId={}, status={}", planId, plan.getStatus());
            return;
        }
        if (plan.getSendAt() == null) {
            log.warn("[NotificationPlanJob] 通知计划 sendAt 为空，跳过创建任务，planId={}", planId);
            return;
        }

        jobService.create(new JobDefinition("notification.plan.fanout", 1, ObservabilityContext.ensureOperationId(),
                planDedupeKey(planId), "notify-plan", String.valueOf(planId),
                new NotificationPlanJobPayload(planId), plan.getSendAt(), 6));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void replaceEventReminder(TargetType type, Long id, String title, java.time.LocalDateTime sendAt) {
        if ((type != TargetType.ACTIVITY && type != TargetType.EXAM) || id == null)
            throw ContractProblemException.conflict("conflict", "提醒来源不合法");
        int sourceType = type == TargetType.ACTIVITY ? 1 : 2;
        reminderReconcileService.reconcile(sourceType, id, 0L, List.of(), LocalDateTime.now(TimeConfig.BUSINESS_ZONE));
        // A non-null legacy sendAt is intentionally ignored. Canonical owners evaluate their
        // subject-specific Timeline policy and call reconcileReminders with a real generation.
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void reconcileReminders(TargetType type, Long id, long generation,
                                   List<ReminderSpec> expected, LocalDateTime now) {
        if ((type != TargetType.ACTIVITY && type != TargetType.EXAM) || id == null) {
            throw ContractProblemException.conflict("conflict", "提醒来源不合法");
        }
        reminderReconcileService.reconcile(type == TargetType.ACTIVITY ? 1 : 2,
                id, generation, expected, now);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void cancelActivityPlans(Long activityId) {
        if (activityId == null) {
            throw ContractProblemException.badRequest("activityId 不能为空");
        }
        List<Long> planIds = notifyPlanMapper.selectIdsBySource(1, activityId);
        notifyPlanMapper.cancelBySource(1, activityId);
        planIds.forEach(id -> jobService.cancelPending("notification.plan.fanout", planDedupeKey(id)));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueueActivityBusinessNotification(Long activityId, String eventKey, String title, String content) {
        if (activityId == null || eventKey == null || eventKey.isBlank()) {
            throw ContractProblemException.badRequest("活动通知事件身份不完整");
        }
        jobService.create(new JobDefinition(
                "activity.business-notification.fanout", 1, ObservabilityContext.ensureOperationId(),
                "activity:" + activityId + ":event:" + eventKey,
                "activity", String.valueOf(activityId),
                new ActivityBusinessNotificationJobPayload(activityId, eventKey, title, content),
                LocalDateTime.now(TimeConfig.BUSINESS_ZONE), 6));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueueBusinessNotification(TargetType targetType, Long targetId, String eventIdentity,
                                            NotifyType notificationType, String recipientScope,
                                            String title, String content) {
        enqueueBusinessNotification(targetType, targetId, eventIdentity, notificationType, recipientScope, title, content, null);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueueBusinessNotification(TargetType targetType, Long targetId, String eventIdentity,
            NotifyType notificationType, String recipientScope, String title, String content,
            NotificationContent.Snapshot snapshot) {
        if (sources.stream().noneMatch(owner->owner.targetType()==targetType) || targetId == null
                || eventIdentity == null || eventIdentity.isBlank() || !isEventNotification(notificationType)) {
            throw ContractProblemException.conflict("conflict", "业务通知事件身份不完整");
        }
        BusinessNotificationJobPayload payload = new BusinessNotificationJobPayload(
                targetType.getCode(), targetId, eventIdentity, notificationType.getCode(),
                recipientScope, title, content, snapshot, NotificationObservation.now());
        jobService.create(new JobDefinition("business-notification.fanout", 1,
                ObservabilityContext.ensureOperationId(), eventIdentity, targetType.name(),
                String.valueOf(targetId), payload, LocalDateTime.now(TimeConfig.BUSINESS_ZONE), 6));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void processNotificationPayload(NotifyPayload payload) {
        creationService.accept(payload);
    }

    private String planDedupeKey(Long planId) {
        return "plan:" + planId + ":fanout";
    }

    private boolean isEventNotification(NotifyType type) {
        NotificationCategory category = NotificationCategory.of(type);
        return category == NotificationCategory.ACTIVITY || category == NotificationCategory.PUBLIC_EVENT;
    }
}
