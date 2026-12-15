package cn.jualn.miniapp.module.notify.service.delivery;
import cn.jualn.miniapp.module.notify.service.inbox.NotificationInboxService;

import cn.jualn.miniapp.config.TimeConfig;

import cn.jualn.miniapp.module.notify.channel.NotificationChannels;

import cn.jualn.miniapp.module.notify.model.NotifyType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.observability.ObservabilityContext;
import cn.jualn.miniapp.infrastructure.async.job.JobDefinition;
import cn.jualn.miniapp.infrastructure.async.job.JobService;
import cn.jualn.miniapp.module.notify.async.NotificationDeliveryJobPayload;
import cn.jualn.miniapp.module.notify.entity.Notification;
import cn.jualn.miniapp.module.notify.entity.NotificationDelivery;
import cn.jualn.miniapp.module.notify.mapper.NotificationDeliveryMapper;
import cn.jualn.miniapp.module.notify.model.NotificationCategory;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Set;
import cn.jualn.miniapp.module.notify.model.NotificationChannel;

/** Creates durable channel intents inside the notification owner's transaction; never sends. */
@Service
@RequiredArgsConstructor
public class NotificationDeliveryService {
    private static final String WECHAT_CHANNEL = "WECHAT_OFFICIAL_ACCOUNT";

    private final NotificationDeliveryMapper deliveryMapper;
    private final NotificationInboxService inboxService;
    private final JobService jobService;
    private final ObjectMapper objectMapper;
    private final NotificationChannels channels;

    @Transactional(propagation = Propagation.MANDATORY)
    public boolean planCanonicalDeliveries(Notification notification, NotifyType type,
                                           Set<NotificationChannel> enabledChannels) {
        if (notification == null || notification.getId() == null || enabledChannels == null) return false;
        boolean visible = false;
        if (enabledChannels.contains(NotificationChannel.IN_APP)) {
            inboxService.enter(notification);
            deliveryMapper.insert(NotificationDelivery.builder()
                    .notificationId(notification.getId()).notificationType(notification.getType())
                    .preferenceCategory(NotificationCategory.of(NotifyType.fromCode(notification.getType())) == null ? null : NotificationCategory.of(NotifyType.fromCode(notification.getType())).name())
                    .channel(NotificationChannel.IN_APP.name())
                    .status("DELIVERED")
                    .attemptCount(0)
                    .deliveredAt(LocalDateTime.now(TimeConfig.BUSINESS_ZONE))
                    .build());
            visible = true;
        }
        if (type != null && enabledChannels.contains(NotificationChannel.WECHAT_OFFICIAL_ACCOUNT)
                && channels.available(WECHAT_CHANNEL,type)) {
            createExternalDelivery(notification, type, WECHAT_CHANNEL);
        }
        if (type != null && enabledChannels.contains(NotificationChannel.WECHAT_MINI_PROGRAM)
                && channels.available(NotificationChannel.WECHAT_MINI_PROGRAM.name(),type)) {
            createExternalDelivery(notification, type, NotificationChannel.WECHAT_MINI_PROGRAM.name());
        }
        return visible;
    }

    private void createExternalDelivery(Notification notification, NotifyType type, String channel) {
        NotificationDelivery delivery = NotificationDelivery.builder()
                .notificationId(notification.getId()).notificationType(notification.getType())
                    .preferenceCategory(NotificationCategory.of(NotifyType.fromCode(notification.getType())) == null ? null : NotificationCategory.of(NotifyType.fromCode(notification.getType())).name())
                .channel(channel)
                .status("PENDING")
                .attemptCount(0)
                .build();
        try {
            var snapshot = channels.find(channel).prepare(type, FrozenDeliveryContent.read(objectMapper, notification));
            if (snapshot == null) throw ContractProblemException.badRequest("模板快照缺失");
            String json = objectMapper.writeValueAsString(snapshot);
            if (json.length() > 32768) throw ContractProblemException.badRequest("模板快照超过限制");
            delivery.setTemplateSnapshotVersion(1);
            delivery.setTemplateSnapshot(json);
        } catch (ContractProblemException invalid) {
            delivery.setStatus("FAILED");
            delivery.setResultCategory("validation");
            delivery.setLastErrorMessage("Template snapshot could not be prepared");
            deliveryMapper.insert(delivery);
            return; // External validation failure must not roll back the IN_APP entry.
        } catch (com.fasterxml.jackson.core.JsonProcessingException invalid) {
            throw new IllegalStateException("Template snapshot serialization failed");
        }
        deliveryMapper.insert(delivery);
        jobService.create(new JobDefinition(
                "notification.wechat-deliver", 2, ObservabilityContext.ensureOperationId(),
                "delivery:" + delivery.getId(), "notification-delivery", String.valueOf(delivery.getId()),
                new NotificationDeliveryJobPayload(delivery.getId()), LocalDateTime.now(TimeConfig.BUSINESS_ZONE), 4));
    }

}
