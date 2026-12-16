package cn.jualn.miniapp.module.notify.service.creation;

import cn.jualn.miniapp.module.notify.api.NotificationCreator;
import cn.jualn.miniapp.module.notify.api.ReminderPlanView;

import cn.jualn.miniapp.module.notify.payload.NotifyPayload;
import java.util.List;

/** Owned producer and batch entry points. New business producers use NotificationCreator. */
public interface NotificationAcceptance extends NotificationCreator {
    void accept(NotifyPayload payload);
    void acceptBatch(List<NotifyPayload> payloads);

    /** Only for the Activity worker after it has locked and rechecked the current reminder intent. */
    void acceptActivityReminders(List<NotifyPayload> payloads, ReminderPlanView plan);
}
