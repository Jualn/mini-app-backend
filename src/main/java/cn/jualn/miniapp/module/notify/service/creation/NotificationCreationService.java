package cn.jualn.miniapp.module.notify.service.creation;

import cn.jualn.miniapp.module.notify.entity.NotificationControls;
import cn.jualn.miniapp.common.constant.RedisKeyConstant;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.notify.api.NotificationSource;
import cn.jualn.miniapp.module.notify.api.ReminderPlanView;
import cn.jualn.miniapp.module.notify.service.reminder.ReminderOccurrence;
import cn.jualn.miniapp.module.notify.entity.Notification;
import cn.jualn.miniapp.module.notify.entity.NotificationPreference;
import cn.jualn.miniapp.module.notify.mapper.NotificationMapper;
import cn.jualn.miniapp.module.notify.mapper.NotificationPreferenceMapper;
import cn.jualn.miniapp.module.notify.model.NotificationCategory;
import cn.jualn.miniapp.module.notify.model.NotificationChannel;
import cn.jualn.miniapp.module.notify.payload.NotifyPayload;
import cn.jualn.miniapp.module.notify.service.NotificationObservation;
import cn.jualn.miniapp.module.notify.service.delivery.NotificationDeliveryService;
import cn.jualn.miniapp.module.subject.service.SubjectExistenceService;
import cn.jualn.miniapp.module.user.service.recipient.UserNotificationIdentityService;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiPredicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationCreationService implements NotificationAcceptance {
    private final NotificationMapper notificationMapper;
    private final MeterRegistry meters;
    private final NotificationDeliveryService deliveryService;
    private final RedisService redisService;
    private final SubjectExistenceService targetValidator;
    private final ObjectMapper objectMapper;
    private final NotificationPreferenceMapper preferenceMapper;
    private final UserNotificationIdentityService userIdentities;
    private final List<NotificationSource> sources;

    /** Stable internal entry. Invalid input and conflicting identities fail the caller transaction. */
    @Transactional(rollbackFor = Exception.class)
    public Result create(NotifyPayload payload) {
        if (payload == null || payload.getReceiverId() == null || payload.getReceiverId() <= 0
                || payload.getType() == null || payload.getSourceKey() == null
                || payload.getSourceKey().isBlank() || payload.getSourceKey().length() > 190
                || payload.getTitle() == null || payload.getTitle().isBlank() || payload.getTitle().length()>200
                || payload.getContent()!=null && payload.getContent().length()>512
                || payload.getAllowedChannels()!=null && payload.getAllowedChannels().stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("Notification identity, recipient, type and title are required");
        }
        PlanningSnapshot planning=planningSnapshot(List.of(payload.getReceiverId()));
        return processNotificationPayload(payload, planning, targetValidator::exists, false);
    }

    @Transactional(rollbackFor = Exception.class)
    public void accept(NotifyPayload payload) {
        if (payload == null) return;
        processNotificationPayload(payload, planningSnapshot(java.util.Collections.singletonList(payload.getReceiverId())),
                targetValidator::exists, false);
    }

    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public void acceptBatch(List<NotifyPayload> payloads) {
        acceptBatch(payloads, null);
    }

    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public void acceptActivityReminders(List<NotifyPayload> payloads, ReminderPlanView plan) {
        for (var payload : payloads) ReminderOccurrence.requireActivity(plan, payload);
        acceptBatch(payloads, plan);
    }

    private void acceptBatch(List<NotifyPayload> payloads, ReminderPlanView activityPlan) {
        PlanningSnapshot planning = planningSnapshot(payloads.stream().map(NotifyPayload::getReceiverId).toList());
        // One bounded fan-out batch, one transaction-visible existence read per event.
        // Never cache recipient eligibility or require a live target before receipt replay.
        Map<EventTarget, Boolean> events = new HashMap<>();
        BiPredicate<TargetType, Long> exists = (type, id) -> {
            if (type != TargetType.ACTIVITY && type != TargetType.EXAM) return targetValidator.exists(type, id);
            return events.computeIfAbsent(new EventTarget(type, id), key -> targetValidator.exists(key.type(), key.id()));
        };
        for (NotifyPayload payload : payloads) processNotificationPayload(payload, planning, exists, activityPlan != null);
    }

    private Result processNotificationPayload(NotifyPayload payload, PlanningSnapshot planning,
                                              BiPredicate<TargetType, Long> targetExists, boolean activityOccurrence) {
        if (payload == null || payload.getReceiverId() == null || payload.getType() == null) {
            log.warn("[Notify] payload 非法，缺少 receiverId 或 type");
            return new Result(Outcome.SKIPPED, null);
        }

        NotificationCategory category = NotificationCategory.of(payload.getType());
        if (category == null) return new Result(Outcome.SKIPPED, null);
        var snapshot = NotificationContentSnapshot.freeze(payload, category, sources, objectMapper);
        String source = payload.getSourceKey() == null ? null : NotificationReceiptIdentity.digest(payload.getSourceKey());
        String identity = NotificationReceiptIdentity.identity(payload);
        String content = snapshot.digest();
        if (source != null) {
            notificationMapper.claimSource(source, identity, content, NotificationObservation.now());
            var receipt = notificationMapper.lockSource(source);
            if (activityOccurrence && (receipt == null || !source.equals(receipt.getSourceDigest())
                    || receipt.getNotificationId() == null || receipt.getNotificationId() < 0)) {
                throw new IllegalStateException("Activity reminder receipt could not be verified");
            }
            if (receipt != null) {
                // A new catch-up generation can change the plan ID or presentation, never the recipient
                // or business anchor. A completed occurrence owns its original content and all channels.
                boolean completed = receipt.getNotificationId() != null && receipt.getNotificationId() > 0;
                if (!identity.equals(receipt.getIdentityDigest())
                        || (!(activityOccurrence && completed) && receipt.getContentDigest() != null
                            && !content.equals(receipt.getContentDigest())))
                    throw new IllegalStateException("Notification source identity conflicts with its original fact");
                if (completed) {
                    afterCommit(()->meters.counter("jualn.notification.creation","result","dedupe_suppressed").increment());
                    return new Result(Outcome.DUPLICATE, receipt.getNotificationId());
                }
            }
            Notification previous = notificationMapper.selectBySourceForUpdate(payload.getSourceKey());
            if (previous != null) {
                if (!Objects.equals(previous.getUserId(), payload.getReceiverId())
                        || !Objects.equals(previous.getType(), payload.getType().getCode())
                        || !Objects.equals(previous.getSenderId(), payload.getSenderId())
                        || !Objects.equals(previous.getTargetId(), payload.getTargetId())
                        || !Objects.equals(previous.getTargetType(), payload.getTargetType() == null ? null : payload.getTargetType().getCode())
                        || (activityOccurrence ? !payload.getSourceKey().equals(previous.getSourceKey())
                                               : !Objects.equals(previous.getContentPayload(), snapshot.json())))
                    throw new IllegalStateException("Notification source conflicts with historical fact");
                if (activityOccurrence) {
                    // A pre-receipt row has no trustworthy original digest; do not attribute this new plan to it.
                    if (notificationMapper.finishHistoricalReminder(source, previous.getId(), previous.getCreatedAt()) != 1)
                        throw new IllegalStateException("Historical Activity reminder receipt was not linked");
                } else {
                    notificationMapper.finishSource(source, previous.getId(), previous.getCreatedAt());
                }
                return new Result(Outcome.DUPLICATE, previous.getId());
            }
        }

        if (Objects.equals(payload.getSenderId(), payload.getReceiverId())) {
            return new Result(Outcome.SKIPPED, null);
        }
        if (shouldValidateTarget(payload)
                && !targetExists.test(payload.getTargetType(), payload.getTargetId())) {
            log.debug("[Notify] target 不存在，跳过，targetType={}, targetId={}",
                    payload.getTargetType(), payload.getTargetId());
            return new Result(Outcome.SKIPPED, null);
        }

        Notification notification = Notification.builder()
                // notification.created_at is second precision; avoid MySQL rounding into the future.
                .createdAt(LocalDateTime.now(TimeConfig.BUSINESS_ZONE).truncatedTo(java.time.temporal.ChronoUnit.SECONDS))
                .userId(payload.getReceiverId())
                .senderId(payload.getSenderId())
                .type(payload.getType().getCode())
                .title(payload.getTitle())
                .content(payload.getContent()==null ? "" : payload.getContent())
                .contentSchemaVersion(1)
                .contentPayload(snapshot.json())
                .targetType(payload.getTargetType() != null ? payload.getTargetType().getCode() : null)
                .targetId(payload.getTargetId())
                .sourceKey(payload.getSourceKey())
                .inboxGeneration("V1")
                .isRead(0)
                .build();

        // Source ownership was serialized above. Any other uniqueness failure is not dedupe.
        notificationMapper.insert(notification);
        if (source != null) {
            int linked = notificationMapper.finishSource(source, notification.getId(), notification.getCreatedAt());
            if (activityOccurrence && linked != 1) throw new IllegalStateException("Activity reminder receipt was not linked");
        }
        afterCommit(() -> meters.counter("jualn.notification.creation", "result", "created").increment());
        boolean visible = deliveryService.planCanonicalDeliveries(notification, payload.getType(),
                planning.channelsFor(payload, category));
        if (visible) afterCommit(() -> redisService.delete(RedisKeyConstant.userUnreadCount(payload.getReceiverId())));
        return new Result(Outcome.CREATED, notification.getId());
    }

    private PlanningSnapshot planningSnapshot(Collection<Long> rawUserIds) {
        List<Long> userIds = rawUserIds == null ? List.of() : rawUserIds.stream()
                .filter(Objects::nonNull).distinct().toList();
        if (userIds.isEmpty()) return new PlanningSnapshot(Map.of(), Set.of(), Map.of());
        Set<Long> miniProgramUsers = userIdentities.miniProgramUsers(userIds);
        Map<PreferenceKey, Set<NotificationChannel>> enabled = new HashMap<>();
        // Overrides are sparse. Allocate a set only for recipient/category pairs with a row.
        for (NotificationPreference preference : preferenceMapper.selectByUserIds(userIds)) {
            NotificationCategory category = NotificationCategory.valueOf(preference.getCategory());
            NotificationChannel channel = NotificationChannel.valueOf(preference.getChannel());
            Set<NotificationChannel> channels = enabled.computeIfAbsent(
                    new PreferenceKey(preference.getUserId(), category), ignored -> new HashSet<>(NotificationChannel.ENABLED_BY_DEFAULT));
            if (Boolean.TRUE.equals(preference.getEnabled())) channels.add(channel); else channels.remove(channel);
        }
        var controls = new HashMap<Long, NotificationControls>();
        for (var row : preferenceMapper.selectControls(userIds)) controls.put(row.userId(), row);
        return new PlanningSnapshot(enabled, Set.copyOf(miniProgramUsers), controls);
    }

    private void afterCommit(Runnable action) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) throw new IllegalStateException("Notification transaction required");
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() { action.run(); }
        });
    }
    private boolean shouldValidateTarget(NotifyPayload payload) {
        return payload.getTargetType() != null && payload.getTargetId() != null;
    }

    private record EventTarget(TargetType type, long id) { }
    private record PreferenceKey(Long userId, NotificationCategory category) { }

    private record PlanningSnapshot(Map<PreferenceKey, Set<NotificationChannel>> enabledChannels,
                                    Set<Long> miniProgramUsers, Map<Long, NotificationControls> controls) {
        Set<NotificationChannel> channelsFor(NotifyPayload payload, NotificationCategory category) {
            var key = new PreferenceKey(payload.getReceiverId(), category);
            var enabled = new HashSet<>(enabledChannels.getOrDefault(key, NotificationChannel.ENABLED_BY_DEFAULT));
            var control = controls.get(payload.getReceiverId());
            if (control != null) {
                if (!control.notificationsEnabled()) enabled.clear();
                if (!control.wechatMiniProgramEnabled()) enabled.remove(NotificationChannel.WECHAT_MINI_PROGRAM);
            }
            if (payload.getAllowedChannels() != null) enabled.retainAll(payload.getAllowedChannels());
            // A stored preference cannot enable the disabled product or supply a missing identity.
            enabled.remove(NotificationChannel.WECHAT_OFFICIAL_ACCOUNT);
            if (!miniProgramUsers.contains(payload.getReceiverId())) enabled.remove(NotificationChannel.WECHAT_MINI_PROGRAM);
            return enabled;
        }
    }
}
