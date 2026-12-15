package cn.jualn.miniapp.module.notify.service;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.module.notify.bo.NotificationCenterBO;
import cn.jualn.miniapp.module.notify.enums.NotifyType;
import cn.jualn.miniapp.module.notify.payload.NotifyPayload;
import cn.jualn.miniapp.module.notify.reminder.ReminderSpec;

import java.time.LocalDateTime;
import java.util.List;

/** Producer operations only. Business owners choose recipients, rules and event identity. */
public interface NotifyService {
    void processNotificationPayload(NotifyPayload payload);

    void enqueueBusinessNotification(TargetType targetType, Long targetId, String eventIdentity,
                                     NotifyType notificationType, String recipientScope, String title, String content);

    void enqueueBusinessNotification(TargetType targetType, Long targetId, String eventIdentity,
                                     NotifyType notificationType, String recipientScope, String title, String content,
                                     NotificationCenterBO.Snapshot snapshot);

    void reconcileReminders(TargetType type, Long id, long generation, List<ReminderSpec> expected, LocalDateTime now);

    /** Legacy compatibility: cancels active plans only, never invents a reminder rule. */
    void replaceEventReminder(TargetType type, Long id, String title, LocalDateTime sendAt);

    void cancelActivityPlans(Long activityId);
}
