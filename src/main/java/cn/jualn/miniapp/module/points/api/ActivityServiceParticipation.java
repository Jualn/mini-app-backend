package cn.jualn.miniapp.module.points.api;

import com.fasterxml.jackson.databind.JsonNode;

/** Service item/session facts used by Activity inside its existing publication and registration transactions. */
public interface ActivityServiceParticipation {
    void validatePlan(String organizationId, String title, JsonNode plan);
    String createItem(String organizationId, String title, long activityId, long actor, JsonNode plan);
    String createSession(String itemId, long actor, JsonNode arrangement);
    record AttendanceRule(String mode, Integer minutes, String startsAt, String endsAt) {}

    record SessionView(String sessionId, String title, String date, AttendanceRule attendanceRule,
                       Integer estimatedMinutes, boolean selectable) {}

    SessionView sessionView(String sessionId, boolean selectable);
    boolean creditEnabled(String itemId);
    void assign(String itemId, String sessionId, String person, long registration, long user);
    String assigned(long registration);
    void release(long registration);
}
