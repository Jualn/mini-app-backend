package cn.jualn.miniapp.module.publicevent.service.management;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.notify.api.NotifyService;
import cn.jualn.miniapp.module.notify.model.NotificationContent;
import cn.jualn.miniapp.module.notify.model.NotifyType;
import cn.jualn.miniapp.module.publicevent.entity.PublicEvent;
import cn.jualn.miniapp.module.publicevent.service.reminder.PublicEventReminderPolicy;
import cn.jualn.miniapp.module.timeline.bo.TimelineFactBO;
import cn.jualn.miniapp.module.timeline.service.ActionableTimelineChangeDetector;
import cn.jualn.miniapp.module.timeline.service.TimelineService;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 由草稿替换和状态迁移在原事务内调用，冻结通知事实而不负责投递。 */
@Service
@RequiredArgsConstructor
public class PublicEventNotifications {
    private static final PublicEventReminderPolicy REMINDER_POLICY =
            new PublicEventReminderPolicy();
    private final TimelineService timelineService;
    private final NotifyService notifyService;

    void clearReminder(Long id, String title) {
        notifyService.replaceEventReminder(TargetType.EXAM, id, title, null);
    }

    void cancelled(Long id, PublicEvent changed) {
        notifyService.enqueueBusinessNotification(TargetType.EXAM, id,
                "public-event:" + id + ":cancel:v" + changed.getContractVersion(),
                NotifyType.PUBLIC_EVENT_CANCELLED, "SUBSCRIBERS",
                "公共事项已取消", "公共事项「" + changed.getTitle() + "」已取消",
                subjectSnapshot(changed, "公共事项已取消", "公共事项「" + changed.getTitle() + "」已取消"));
    }

    void refreshEventReminder(PublicEvent exam) {
        LocalDateTime now = LocalDateTime.now(TimeConfig.BUSINESS_ZONE);
        List<TimelineFactBO> timeline =
                timelineService.listTimelinesByTarget(TargetType.EXAM, exam.getId());
        notifyService.reconcileReminders(TargetType.EXAM, exam.getId(),
                exam.getContractVersion() == null ? 0L : exam.getContractVersion(),
                REMINDER_POLICY.evaluate(exam, timeline, now), now);
    }

    void enqueuePublicEventActionableChanges(PublicEvent saved,
            List<TimelineFactBO> previousTimeline,
            List<TimelineFactBO> currentTimeline) {
        long version = saved.getContractVersion() == null ? 1L : saved.getContractVersion();
        Set<String> semantics = Set.of("PUBLIC_EVENT_START", "REGISTRATION_END");
        if (ActionableTimelineChangeDetector.exactTimeChanged(
                previousTimeline, currentTimeline, semantics)) {
            notifyService.enqueueBusinessNotification(TargetType.EXAM, saved.getId(),
                    "public-event:" + saved.getId() + ":time:v" + version,
                    NotifyType.PUBLIC_EVENT_TIME_CHANGED, "SUBSCRIBERS",
                    "公共事项时间已变更", "公共事项「" + saved.getTitle() + "」的行动时间已变更",
                    changeSnapshot(saved, "公共事项时间已变更", ActionableTimelineChangeDetector
                            .timeChanges(previousTimeline, currentTimeline, semantics)));
        }
        if (ActionableTimelineChangeDetector.effectiveLocationChanged(
                previousTimeline, currentTimeline, semantics)) {
            notifyService.enqueueBusinessNotification(TargetType.EXAM, saved.getId(),
                    "public-event:" + saved.getId() + ":location:v" + version,
                    NotifyType.PUBLIC_EVENT_LOCATION_CHANGED, "SUBSCRIBERS",
                    "公共事项地点已变更", "公共事项「" + saved.getTitle() + "」的行动地点已变更",
                    changeSnapshot(saved, "公共事项地点已变更", ActionableTimelineChangeDetector
                            .locationChanges(previousTimeline, currentTimeline, semantics)));
        }
    }

    private NotificationContent.Snapshot subjectSnapshot(PublicEvent event, String title, String body) {
        String id = event.getId().toString();
        return new NotificationContent.Snapshot(
                new NotificationContent.Presentation(title, body, null, null, null, event.getTitle(), null),
                null, new NotificationContent.Subject("PUBLIC_EVENT", id),
                new NotificationContent.Target("PUBLIC_EVENT_DETAIL", null, null, null, id));
    }

    private NotificationContent.Snapshot changeSnapshot(PublicEvent event, String title,
            List<ActionableTimelineChangeDetector.Change> changes) {
        String id = event.getId().toString();
        return new NotificationContent.Snapshot(
                new NotificationContent.Presentation(title, null, event.getTitle(), null,
                        changes.stream().map(change -> new NotificationContent.Change(
                                change.label(), change.before(), change.after())).toList(), event.getTitle(), null), null,
                new NotificationContent.Subject("PUBLIC_EVENT", id),
                new NotificationContent.Target("PUBLIC_EVENT_DETAIL", null, null, null, id));
    }
}
