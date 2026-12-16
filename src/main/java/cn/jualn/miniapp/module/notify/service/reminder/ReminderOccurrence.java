package cn.jualn.miniapp.module.notify.service.reminder;

import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.module.notify.api.ReminderPlanView;
import cn.jualn.miniapp.module.notify.model.NotificationCategory;
import cn.jualn.miniapp.module.notify.model.NotifyType;
import cn.jualn.miniapp.module.notify.payload.NotifyPayload;
import java.util.Objects;

import cn.jualn.miniapp.module.notify.entity.NotifyPlan;

/** Scheduling identity and offset are deliberately absent from canonical business identity. */
public final class ReminderOccurrence {
    private ReminderOccurrence() { }

    public static boolean isTimedActivity(Integer sourceType, NotifyType type) {
        return Integer.valueOf(1).equals(sourceType) && type != null && type.isTimedReminder()
                && NotificationCategory.of(type) == NotificationCategory.ACTIVITY;
    }

    /** Prove an exact occurrence from the locked Activity plan, not a caller-controlled key prefix. */
    public static void requireActivity(ReminderPlanView plan, NotifyPayload payload) {
        if (plan == null || payload == null || !isTimedActivity(plan.getSourceType(), payload.getType())
                || !(Integer.valueOf(1).equals(plan.getStatus()) || Integer.valueOf(3).equals(plan.getStatus()))
                || plan.getId() == null || plan.getId() <= 0 || plan.getSourceId() == null || plan.getSourceId() <= 0
                || plan.getSubjectStartsAt() == null
                || payload.getReceiverId() == null || payload.getReceiverId() <= 0 || payload.getSenderId() != null
                || payload.getAllowedChannels() != null || payload.getTargetType() != TargetType.ACTIVITY
                || !plan.getSourceId().equals(payload.getTargetId()) || !plan.getId().equals(payload.getReminderPlanId())
                || !plan.getSubjectStartsAt().equals(payload.getBusinessTime())
                || !Objects.equals(plan.getNotifyType(), payload.getType().getCode())
                || !sourceKey(plan, payload.getReceiverId()).equals(payload.getSourceKey())) {
            throw new IllegalArgumentException("Activity reminder does not match its execution plan");
        }
    }
    public static String sourceKey(NotifyPlan plan, long userId) {
        return sourceKey(ReminderPlanSnapshot.of(plan), userId);
    }

    public static String sourceKey(ReminderPlanView plan, long userId) {
        var type = NotifyType.fromCode(plan.getNotifyType());
        if (type != null && type.isTimedReminder()
                && (plan.getSubjectStartsAt() == null || plan.getSourceId() == null)) {
            throw new IllegalStateException("Canonical reminder has no frozen business anchor; reconcile before execution");
        }
        if (type == null || !type.isTimedReminder()) {
            // Pre-anchor compatibility plans cannot invent an occurrence from sendAt or current subject state.
            return "plan:" + plan.getId() + ":user:" + userId;
        }
        return "reminder:" + plan.getSourceType() + ":" + plan.getSourceId() + ":" + plan.getNotifyType()
                + ":" + plan.getSubjectStartsAt().atZone(TimeConfig.BUSINESS_ZONE).toInstant()
                + ":user:" + userId;
    }
}
