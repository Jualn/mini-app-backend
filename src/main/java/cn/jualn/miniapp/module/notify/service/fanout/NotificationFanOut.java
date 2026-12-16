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
        var owner = statusOwner(1);
        if (!owner.lockCurrentAndEligible(intent, now)) return;
        if (context != null) context.requireOwnership();
        var candidates = source(1).recipients(payload.activityId(), rule.recipientScope(),
                payload.userId() - 1, payload.userId(), 1);
        if (!candidates.contains(payload.userId())
                || !owner.eligibleRecipients(payload.activityId(), rule.notificationType().getCode(), candidates)
                        .contains(payload.userId())) return;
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
            NotifyPlan batchPlan = plan;
            long batchLastId = lastId;
            Batch batch = transactionTemplate.execute(tx -> {
                var intent = reminderIntent(batchPlan);
                boolean broadcast = Integer.valueOf(3).equals(batchPlan.getSourceType());
                var owner = broadcast ? null : statusOwner(batchPlan.getSourceType());
                if (owner != null && !owner.lockCurrentAndEligible(intent,
                        LocalDateTime.now(TimeConfig.BUSINESS_ZONE))) return null;
                if (context != null) context.requireOwnership();
                NotifyPlan currentPlan = notifyPlanMapper.selectById(planId);
                if (currentPlan == null || !Integer.valueOf(3).equals(currentPlan.getStatus())
                        || !java.util.Objects.equals(currentPlan.getSourceType(), batchPlan.getSourceType())
                        || !java.util.Objects.equals(reminderIntent(currentPlan), intent)) return null;
                // Read the raw page once under the owner/fence. A second LIMIT after a new relationship
                // joins could push the original last candidate out of the recheck and skip it forever.
                var candidates = queryUserIds(currentPlan, batchLastId, upperBound);
                if (candidates.isEmpty()) return new Batch(candidates, 0);
                var qualified = broadcast ? candidates
                        : owner.eligibleRecipients(currentPlan.getSourceId(), currentPlan.getNotifyType(), candidates);
                var payloads = buildNotifyPayloads(qualified, currentPlan);
                creationService.acceptBatch(payloads);
                return new Batch(candidates, qualified.size());
            });
            if (batch == null) {
                transactionTemplate.executeWithoutResult(tx -> {
                    if (context != null) context.requireOwnership();
                    notifyPlanMapper.cancelPlan(planId);
                });
                return;
            }
            meters.counter("jualn.notification.recipients", "type", "reminder").increment(batch.eligible());
            total += batch.eligible();
            if (batch.finished(upperBound)) break;
            lastId = batch.lastId();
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
        // An Activity plan must never bypass its relationship set via the legacy broadcast bit.
        if (!Integer.valueOf(1).equals(plan.getSourceType()) && Integer.valueOf(1).equals(plan.getScope()))
            return userService.listAllUserIds(lastId, BATCH_SIZE).stream().filter(id->id<=upperBound).toList();
        return source(plan.getSourceType()).recipients(plan.getSourceId(),plan.getRecipientScope(),lastId,upperBound,BATCH_SIZE);
    }

    private List<NotifyPayload> buildNotifyPayloads(List<Long> users, NotifyPlan plan) {
        if (Integer.valueOf(3).equals(plan.getSourceType())) return users.stream().map(user -> NotifyPayload.builder()
            .receiverId(user).type(NotifyType.fromCode(plan.getNotifyType())).title(plan.getTitle()).content(plan.getContent())
            .sourceKey("plan:"+plan.getId()+":user:"+user).build()).toList();
        // Preserve the existing historical start-occurrence barrier while reading new business facts once per batch.
        List<Long> eligible = users;
        if (!users.isEmpty() && Integer.valueOf(1).equals(plan.getSourceType()) && Integer.valueOf(8).equals(plan.getNotifyType())
                && plan.getSubjectStartsAt() != null && plan.getSubjectStartsAt().getNano() == 0) {
            var previous = new HashSet<>(notificationMapper.selectHistoricalStartRecipients(users, TargetType.ACTIVITY.getCode(),
                    plan.getSourceId(), cn.jualn.miniapp.common.time.PlatformTime.formatLegacy(plan.getSubjectStartsAt())));
            eligible = users.stream().filter(user -> !previous.contains(user)).toList();
        }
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
        var source = source(targetType);
        var owner = statusOwner(source.sourceType());
        long upperBound = source.upperBound(event.targetId(), event.recipientScope());
        long lastId = 0L;
        while (lastId < upperBound) {
            context.prepareBatch();
            long batchLast = lastId;
            Batch batch = transactionTemplate.execute(tx -> {
                if (!owner.lockBusinessEventEligible(event.targetId(), event.notificationType())) return null;
                context.requireOwnership();
                var candidates = source.recipients(event.targetId(), event.recipientScope(), batchLast, upperBound, BATCH_SIZE);
                if (candidates.isEmpty()) return new Batch(candidates, 0);
                var qualified = owner.eligibleRecipients(event.targetId(), event.notificationType(), candidates);
                var payloads = qualified.stream().map(userId -> NotifyPayload.builder()
                        .receiverId(userId).senderId(null).type(notificationType)
                        .title(event.title()).content(event.content()).targetType(targetType).targetId(event.targetId())
                        .sourceKey(event.eventIdentity() + ":user:" + userId).snapshot(event.snapshot())
                        .occurredAt(event.occurredAt()).build()).toList();
                creationService.acceptBatch(payloads);
                return new Batch(candidates, qualified.size());
            });
            if (batch == null) return;
            meters.counter("jualn.notification.recipients", "type", "business_change").increment(batch.eligible());
            if (batch.finished(upperBound)) return;
            lastId = batch.lastId();
        }
    }

    /** The last raw candidate advances the scan, including an entirely filtered page. */
    private record Batch(List<Long> candidates, int eligible) {
        long lastId() { return candidates.get(candidates.size() - 1); }
        boolean finished(long upper) { return candidates.size() < BATCH_SIZE || lastId() >= upper; }
    }

    private NotificationSource source(TargetType type) {
        return sources.stream().filter(owner->owner.targetType()==type).findFirst()
            .orElseThrow(()->new IllegalArgumentException("Notification source owner is unavailable"));
    }

    private ReminderSubjectStatus statusOwner(int sourceType) {
        return reminderSubjectStatuses.stream().filter(status -> status.sourceType() == sourceType).findFirst()
                .orElseThrow(() -> new IllegalStateException("Reminder eligibility owner is unavailable"));
    }

    private boolean isReminderSubjectCurrent(NotifyPlan plan) {
        if (Integer.valueOf(3).equals(plan.getSourceType())) {
            return true; // legacy broadcast compatibility; no new producer uses ReminderPlan for broadcasts
        }
        if (plan.getSourceId() == null) return false;
        return statusOwner(plan.getSourceType()).isCurrentAndEligible(reminderIntent(plan),
                LocalDateTime.now(TimeConfig.BUSINESS_ZONE));
    }

    private ReminderExecution reminderIntent(NotifyPlan plan) {
        return new ReminderExecution(
                plan.getSourceId() == null ? 0L : plan.getSourceId(), plan.getGeneration(), plan.getTimelineId(),
                plan.getNotifyType(), plan.getRuleKey(), plan.getSubjectStartsAt(), plan.getSendAt());
    }
}
