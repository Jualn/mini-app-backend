package cn.jualn.miniapp.module.notify;

import cn.jualn.miniapp.module.notify.model.NotifyType;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** Expected published types, independent of the production catalog and its ordering. */
public final class NotificationCatalogFixture {
    private NotificationCatalogFixture() { }

    // NotificationChannelCapabilities covers the original release and permits type additions.
    // The Points appeal producer adds two POINTS types (docs/reminder-notification.md).
    private static final Map<String, Set<String>> CATALOG = Map.of(
            "ACTIVITY", Set.of("ACTIVITY_START_REMINDER", "ACTIVITY_REGISTRATION_START_REMINDER",
                    "ACTIVITY_REGISTRATION_DEADLINE_REMINDER", "ACTIVITY_CANCELLED", "ACTIVITY_TIME_CHANGED",
                    "ACTIVITY_LOCATION_CHANGED", "ACTIVITY_ENDED_EARLY"),
            "PUBLIC_EVENT", Set.of("PUBLIC_EVENT_START_REMINDER", "PUBLIC_EVENT_REGISTRATION_DEADLINE_REMINDER",
                    "PUBLIC_EVENT_CANCELLED", "PUBLIC_EVENT_TIME_CHANGED", "PUBLIC_EVENT_LOCATION_CHANGED"),
            "COMMENT", Set.of("POST_COMMENTED"),
            "REPLY", Set.of("COMMENT_REPLIED"),
            "LIKE", Set.of("POST_LIKED", "COMMENT_LIKED"),
            "AUDIT_RESULT", Set.of("AUDIT_RESULT", "POST_CONTENT_HANDLED", "POST_REPORT_RESOLVED"),
            "SYSTEM", Set.of("SYSTEM"),
            "LEARNING_TASK", Set.of("LEARNING_TASK_ASSIGNED", "LEARNING_TASK_ASSIGNMENT_ADDED",
                    "LEARNING_TASK_ASSIGNMENT_REVOKED", "LEARNING_TASK_FIRST_DEADLINE_REMINDER",
                    "LEARNING_TASK_SUPPLEMENT_DEADLINE_REMINDER", "LEARNING_TASK_REVIEW_APPROVED",
                    "LEARNING_TASK_REVIEW_REJECTED", "LEARNING_TASK_CANCELLED", "LEARNING_TASK_DEADLINE_CHANGED"),
            "POINTS", Set.of("SERVICE_PROPOSAL_APPROVED", "SERVICE_PROPOSAL_REJECTED",
                    "COMPETITION_CLAIM_APPROVED", "COMPETITION_CLAIM_REJECTED",
                    "POINTS_APPEAL_DECIDED", "POINTS_ASSESSMENT_APPEAL_DECIDED"));
    private static final Set<String> CHANNELS = Set.of("IN_APP", "WECHAT_MINI_PROGRAM", "WECHAT_OFFICIAL_ACCOUNT");

    public record CatalogEntry(String category, String type, String channel) {}

    public static void assertCompleteCatalog(List<CatalogEntry> actual) {
        var expected = new HashSet<CatalogEntry>();
        CATALOG.forEach((category, types) -> types.forEach(type ->
                CHANNELS.forEach(channel -> expected.add(new CatalogEntry(category, type, channel)))));
        assertEquals(expected, Set.copyOf(actual));
        assertEquals(expected.size(), actual.size(), "duplicate catalog entries");
    }

    public static List<NotifyType> types() {
        return CATALOG.values().stream().flatMap(Set::stream).map(NotifyType::valueOf).toList();
    }
}
