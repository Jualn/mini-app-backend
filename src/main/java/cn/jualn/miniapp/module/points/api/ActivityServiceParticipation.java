package cn.jualn.miniapp.module.points.api;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Service item/session facts used by Activity inside its existing publication and registration transactions. */
public interface ActivityServiceParticipation {
    // The credit JSON is the original persisted evidence, owned and decoded by Points.
    List<String> validateCredit(String organizationId, String title, String category, String creditJson);
    void validateCreditDate(List<String> revisionIds, LocalDate date);
    void validateResponsible(String organizationId, String category, String personId);
    String createItem(String organizationId, String title, long activityId, long actor, String category, String creditJson);
    String createSession(String itemId, long actor, SessionArrangement arrangement);

    record SessionArrangement(String title, LocalDate date, String mode, Integer fixedMinutes,
                              LocalDateTime starts, LocalDateTime ends) {}
    record AttendanceRule(String mode, Integer minutes, String startsAt, String endsAt) {}

    record SessionView(String sessionId, String title, String date, AttendanceRule attendanceRule,
                       Integer estimatedMinutes, boolean selectable) {}

    SessionView sessionView(String sessionId, boolean selectable);
    boolean creditEnabled(String itemId);
    void assign(String itemId, String sessionId, String person, long registration, long user);
    String assigned(long registration);
    void release(long registration);
}
