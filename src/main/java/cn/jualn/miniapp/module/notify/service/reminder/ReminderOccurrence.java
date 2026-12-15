package cn.jualn.miniapp.module.notify.service.reminder;

import cn.jualn.miniapp.config.TimeConfig;

import cn.jualn.miniapp.module.notify.entity.NotifyPlan;

/** Scheduling identity and offset are deliberately absent from canonical business identity. */
public final class ReminderOccurrence {
    private ReminderOccurrence() { }
    public static String sourceKey(NotifyPlan plan, long userId) {
        return sourceKey(ReminderPlanSnapshot.of(plan), userId);
    }

    public static String sourceKey(cn.jualn.miniapp.module.notify.api.ReminderPlanView plan, long userId) {
        var type = cn.jualn.miniapp.module.notify.model.NotifyType.fromCode(plan.getNotifyType());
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
