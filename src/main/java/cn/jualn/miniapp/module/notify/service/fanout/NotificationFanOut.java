package cn.jualn.miniapp.module.notify.service.fanout;

import cn.jualn.miniapp.config.TimeConfig;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.transaction.annotation.Isolation;
import cn.jualn.miniapp.module.notify.reminder.ReminderExecution;
import cn.jualn.miniapp.module.notify.async.ReminderCatchUpPayload;
import cn.jualn.miniapp.module.notify.service.reminder.ReminderPlanSnapshot;
import cn.jualn.miniapp.module.notify.api.NotificationSource;
import cn.jualn.miniapp.module.notify.service.creation.NotificationAcceptance;

import cn.jualn.miniapp.module.notify.model.NotifyType;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.infrastructure.async.job.JobExecutionContext;
import cn.jualn.miniapp.module.notify.entity.Notification;
import cn.jualn.miniapp.module.notify.entity.NotifyPlan;
import cn.jualn.miniapp.module.notify.mapper.NotificationMapper;
import cn.jualn.miniapp.module.notify.mapper.NotifyPlanMapper;
import cn.jualn.miniapp.module.notify.payload.NotifyPayload;
import cn.jualn.miniapp.module.notify.async.BusinessNotificationJobPayload;
import cn.jualn.miniapp.module.notify.reminder.ReminderSubjectStatus;
import cn.jualn.miniapp.module.user.service.recipient.BroadcastRecipients;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Set;
import java.util.HashSet;
import java.time.LocalDateTime;

/** Worker execution only. Batch transactions recheck owner eligibility and the job fence. */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationFanOut {
    private final NotificationMapper notificationMapper;
    private final MeterRegistry meters;
    private final NotifyPlanMapper notifyPlanMapper;
    private final BroadcastRecipients userService;
    private final List<NotificationSource> sources;
    private final TransactionTemplate transactionTemplate;
    private static final int BATCH_SIZE = 100;
    private final NotificationAcceptance creationService;
    private final List<ReminderSubjectStatus> reminderSubjectStatuses;

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public void catchUpReminder(ReminderCatchUpPayload payload, JobExecutionContext context) {
        var rule = payload.rule();
        var now = LocalDateTime.now(TimeConfig.BUSINESS_ZONE);
        if (rule == null || rule.sendAt().isAfter(now) || rule.subjectStartsAt() == null || !rule.subjectStartsAt().isAfter(now)) return;
        var intent = new ReminderExecution(payload.activityId(), null,
                rule.timelineId(), rule.notificationType().getCode(), rule.ruleKey(), rule.subjectStartsAt(), rule.sendAt());
        var owner = reminderSubjectStatuses.stream().filter(status -> status.sourceType() == 1).findFirst();
        if (owner.isEmpty() || !owner.get().lockCurrentAndEligible(intent, now)) return;
        if (context != null) context.requireOwnership();
        if (!source(1).recipients(payload.activityId(), rule.recipientScope(), payload.userId() - 1, payload.userId(), 1).contains(payload.userId())) return;
        var plan = NotifyPlan.builder().sourceType(1).sourceId(payload.activityId()).timelineId(rule.timelineId())
                .ruleKey(rule.ruleKey()).generation(Math.addExact(notifyPlanMapper.maxGeneration(1, payload.activityId(), rule.timelineId(), rule.ruleKey()), 1))
                .recipientScope(rule.recipientScope()).notifyType(rule.notificationType().getCode())
                .title(rule.title()).content(rule.content()).subjectStartsAt(rule.subjectStartsAt()).subjectLocation(rule.subjectLocation())
                .scope(0).scene(rule.ruleKey()).sendAt(rule.sendAt()).status(1)
                .recipientUpperUserId(payload.userId()).completedAt(now).build();
        notifyPlanMapper.insert(plan);
        var notifications = buildNotifyPayloads(List.of(payload.userId()), plan);
        if (!notifications.isEmpty()) creationService.acceptBatch(notifications);
    }

    public void notifyActivitySubscribers(Long activityId, String eventKey, String title, String content) {
        notifyActivitySubscribers(activityId,eventKey,title,content,null);
    }

    public void notifyActivitySubscribers(Long activityId,String eventKey,String title,String content,JobExecutionContext context) {
        if (activityId == null) {
            throw ContractProblemException.badRequest("activityId 不能为空");
        }
        long lastId = 0L;
        while (true) {
            if(context!=null) context.prepareBatch();
            List<Long> userIds = source(1).recipients(activityId, "SUBSCRIBERS", lastId, Long.MAX_VALUE, BATCH_SIZE);
            if (userIds.isEmpty()) {
                return;
            }
            for (Long userId : userIds) {
                NotifyPayload payload = NotifyPayload.builder()
                        .receiverId(userId)
                        .senderId(null)
                        .type(NotifyType.ACTIVITY_REMIND)
                        .title(title)
                        .content(content)
                        .targetType(TargetType.ACTIVITY)
                        .targetId(activityId)
                        .sourceKey("activity:" + activityId + ":event:" + eventKey + ":user:" + userId)
                        .build();
                transactionTemplate.executeWithoutResult(status -> {
                    if(context!=null) context.requireOwnership();
                    creationService.accept(payload);
                });
            }
            if (userIds.size() < BATCH_SIZE) {
                return;
            }
            lastId = userIds.get(userIds.size() - 1);
        }
    }

    // 延迟队列消费，发送消息队列
    public void broadcastPlanFanOut(Long planId) {
        broadcastPlanFanOut(planId, null);
    }

    public void broadcastPlanFanOut(Long planId, JobExecutionContext context) {
        NotifyPlan plan = notifyPlanMapper.selectById(planId);

        if (plan == null || (!Integer.valueOf(0).equals(plan.getStatus())
                && !Integer.valueOf(3).equals(plan.getStatus()))) {
            log.debug("[Broadcast] 计划已处理或不存在，planId={}", planId);
            return;
        }
        if (Integer.valueOf(0).equals(plan.getStatus())) {
            int started = context == null ? notifyPlanMapper.startFanOut(planId)
                    : transactionTemplate.execute(tx -> { context.requireOwnership(); return notifyPlanMapper.startFanOut(planId); });
            if (started != 1) return;
            plan = notifyPlanMapper.selectById(planId);
        }

        long lastId = 0L;
        int total = 0;
        if (plan.getRecipientUpperUserId() == null) {
            long bound = Integer.valueOf(3).equals(plan.getSourceType()) ? Long.MAX_VALUE
                    : source(plan.getSourceType()).upperBound(plan.getSourceId(), plan.getRecipientScope() == null ? "SUBSCRIBERS" : plan.getRecipientScope());
            if (context == null) notifyPlanMapper.freezeRecipientUpperBound(planId, bound);
            else transactionTemplate.executeWithoutResult(tx -> {
                context.requireOwnership(); notifyPlanMapper.freezeRecipientUpperBound(planId, bound);
            });
            plan = notifyPlanMapper.selectById(planId);
            if (plan == null || plan.getRecipientUpperUserId() == null) return;
        }
        long upperBound = plan.getRecipientUpperUserId();

        while (true) {
            if (context != null) context.prepareBatch();
            plan = notifyPlanMapper.selectById(planId);
            if (plan == null || !Integer.valueOf(3).equals(plan.getStatus())) {
                return;
            }
            if (!isReminderSubjectCurrent(plan)) {
                transactionTemplate.executeWithoutResult(status -> {
                    if (context != null) context.requireOwnership();
                    notifyPlanMapper.cancelPlan(planId);
                });
                return;
            }
            List<Long> userIds = queryUserIds(plan, lastId, upperBound);
            if (userIds.isEmpty()) {
                break;
            }

            NotifyPlan batchPlan = plan;
            long batchLastId = lastId;
            Boolean batchValid = transactionTemplate.execute(tx -> {
                var intent = reminderIntent(batchPlan);
                var owner = reminderSubjectStatuses.stream().filter(status -> status.sourceType() == batchPlan.getSourceType()).findFirst();
                if (!Integer.valueOf(3).equals(batchPlan.getSourceType())
                        && (owner.isEmpty() || !owner.get().lockCurrentAndEligible(intent,
                            LocalDateTime.now(TimeConfig.BUSINESS_ZONE)))) return false;
                if (context != null) context.requireOwnership();
                NotifyPlan currentPlan = notifyPlanMapper.selectById(planId);
                if (currentPlan == null || !Integer.valueOf(3).equals(currentPlan.getStatus())
                        || !java.util.Objects.equals(reminderIntent(currentPlan), intent)) return false;
                Set<Long> currentRecipients = new HashSet<>(queryUserIds(currentPlan, batchLastId,
                        userIds.get(userIds.size() - 1)));
                List<NotifyPayload> payloads = buildNotifyPayloads(userIds.stream().filter(currentRecipients::contains).toList(), currentPlan);
                creationService.acceptBatch(payloads);
                return true;
            });
            if (!Boolean.TRUE.equals(batchValid)) {
                transactionTemplate.executeWithoutResult(tx -> {
                    if (context != null) context.requireOwnership();
                    notifyPlanMapper.cancelPlan(planId);
                });
                return;
            }
            meters.counter("jualn.notification.recipients", "type", "reminder").increment(userIds.size());

            total += userIds.size();

            if (userIds.size() < BATCH_SIZE) {
                break;
            }

            lastId = userIds.get(userIds.size() - 1);
            if (lastId >= upperBound) break;
        }

        transactionTemplate.executeWithoutResult(status -> {
            if (context != null) context.requireOwnership();
            notifyPlanMapper.completeFanOut(planId);
        });

        // status=1 records completed fan-out, independent of channel delivery outcomes.
        log.info("[Broadcast] fan-out 完成，planId={}，共 {} 人", planId, total);
    }

    private List<Long> queryUserIds(NotifyPlan plan, long lastId, long upperBound) {
        if (plan == null) return List.of();
        if (Integer.valueOf(1).equals(plan.getScope()))
            return userService.listAllUserIds(lastId, BATCH_SIZE).stream().filter(id->id<=upperBound).toList();
        return source(plan.getSourceType()).recipients(plan.getSourceId(),plan.getRecipientScope(),lastId,upperBound,BATCH_SIZE);
    }

    private List<NotifyPayload> buildNotifyPayloads(List<Long> users, NotifyPlan plan) {
        if (Integer.valueOf(3).equals(plan.getSourceType())) return users.stream().map(user -> NotifyPayload.builder()
            .receiverId(user).type(NotifyType.fromCode(plan.getNotifyType())).title(plan.getTitle()).content(plan.getContent())
            .sourceKey("plan:"+plan.getId()+":user:"+user).build()).toList();
        // Preserve the existing historical start-occurrence barrier while reading new business facts once per batch.
        List<Long> eligible = users;
        if (Integer.valueOf(1).equals(plan.getSourceType()) && Integer.valueOf(8).equals(plan.getNotifyType())
                && plan.getSubjectStartsAt() != null && plan.getSubjectStartsAt().getNano() == 0)
            eligible = users.stream().filter(user -> notificationMapper.selectHistoricalStartOccurrence(user, TargetType.ACTIVITY.getCode(),
                    plan.getSourceId(), cn.jualn.miniapp.common.time.PlatformTime.formatLegacy(plan.getSubjectStartsAt())) == null).toList();
        return source(plan.getSourceType()).reminders(eligible,
                ReminderPlanSnapshot.of(plan));
    }

    private NotificationSource source(int type) {
        return sources.stream().filter(owner->owner.sourceType()==type).findFirst()
            .orElseThrow(()->new IllegalArgumentException("Notification source owner is unavailable"));
    }

    public void broadcastBusinessNotification(BusinessNotificationJobPayload event, JobExecutionContext context) {
        if (event == null || context == null) throw new IllegalArgumentException("owned business event required");
        TargetType targetType = TargetType.fromCode(event.targetType());
        NotifyType notificationType = NotifyType.fromCode(event.notificationType());
        long upperBound = recipientUpperBound(targetType, event.targetId(), event.recipientScope());
        long lastId = 0L;
        while (lastId < upperBound) {
            context.prepareBatch();
            List<Long> recipients = recipientBatch(targetType, event.targetId(), event.recipientScope(),
                    lastId, upperBound);
            if (recipients.isEmpty()) return;
            List<NotifyPayload> payloads = recipients.stream().map(userId -> NotifyPayload.builder()
                    .receiverId(userId).senderId(null).type(notificationType)
                    .title(event.title()).content(event.content()).targetType(targetType).targetId(event.targetId())
                    .sourceKey(event.eventIdentity() + ":user:" + userId).snapshot(event.snapshot()).occurredAt(event.occurredAt()).build()).toList();
            meters.counter("jualn.notification.recipients", "type", "business_change").increment(recipients.size());
            {
                long batchLast = lastId;
                Boolean valid = transactionTemplate.execute(tx -> {
                    var owner = reminderSubjectStatuses.stream().filter(status -> status.sourceType() == source(targetType).sourceType()).findFirst();
                    if (owner.isEmpty() || !owner.get().lockBusinessEventEligible(event.targetId(), event.notificationType())) return false;
                    context.requireOwnership();
                    Set<Long> current = new HashSet<>(recipientBatch(targetType, event.targetId(), event.recipientScope(),
                            batchLast, recipients.get(recipients.size() - 1)));
                    var qualified = payloads.stream().filter(payload -> current.contains(payload.getReceiverId())).toList();
                    creationService.acceptBatch(qualified);
                    return true;
                });
                if (!Boolean.TRUE.equals(valid)) return;
            }
            lastId = recipients.get(recipients.size() - 1);
            if (recipients.size() < BATCH_SIZE) return;
        }
    }

    private NotificationSource source(TargetType type) {
        return sources.stream().filter(owner->owner.targetType()==type).findFirst()
            .orElseThrow(()->new IllegalArgumentException("Notification source owner is unavailable"));
    }
    private long recipientUpperBound(TargetType type, Long id, String scope) { return source(type).upperBound(id,scope); }
    private List<Long> recipientBatch(TargetType type,Long id,String scope,long after,long upper) {
        return source(type).recipients(id,scope,after,upper,BATCH_SIZE);
    }

    private boolean isReminderSubjectCurrent(NotifyPlan plan) {
        if (Integer.valueOf(3).equals(plan.getSourceType())) {
            return true; // legacy broadcast compatibility; no new producer uses ReminderPlan for broadcasts
        }
        if (plan.getSourceId() == null) return false;
        return reminderSubjectStatuses.stream()
                .filter(status -> status.sourceType() == plan.getSourceType())
                .findFirst()
                .map(status -> status.isCurrentAndEligible(reminderIntent(plan),
                        LocalDateTime.now(TimeConfig.BUSINESS_ZONE)))
                .orElse(false);
    }

    private ReminderExecution reminderIntent(NotifyPlan plan) {
        return new ReminderExecution(
                plan.getSourceId() == null ? 0L : plan.getSourceId(), plan.getGeneration(), plan.getTimelineId(),
                plan.getNotifyType(), plan.getRuleKey(), plan.getSubjectStartsAt(), plan.getSendAt());
    }
}
