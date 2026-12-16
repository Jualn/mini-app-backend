package cn.jualn.miniapp.module.notify.reminder;

import java.util.List;

/** Business-owned eligibility check used by the generic fan-out worker. */
public interface ReminderSubjectStatus {
    int sourceType();
    default boolean isCurrentAndEligible(ReminderExecution intent, java.time.LocalDateTime now) {
        return isCurrentAndEligible(intent.sourceId(), intent.generation(), intent.timelineId(), now);
    }
    default boolean lockCurrentAndEligible(ReminderExecution intent, java.time.LocalDateTime now) {
        return isCurrentAndEligible(intent, now);
    }
    default boolean lockBusinessEventEligible(long sourceId, Integer notificationType) { return true; }
    /** Narrow a page of current relationships before creating notifications. Never use this list as a cursor. */
    default List<Long> eligibleRecipients(long sourceId, Integer notificationType, List<Long> candidates) {
        return candidates;
    }
    boolean isCurrentAndEligible(long sourceId, Long generation, Long timelineId,
                                 java.time.LocalDateTime now);
}
