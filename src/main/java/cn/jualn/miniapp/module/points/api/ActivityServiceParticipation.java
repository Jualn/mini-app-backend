package cn.jualn.miniapp.module.points.api;

import java.util.Map;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.config.TimeConfig;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

/** Service item/session facts used by Activity inside its existing publication and registration transactions. */
public interface ActivityServiceParticipation {
    void validateCreditRevision(String organizationId, String category, CreditRevisionReference reference);
    void validateCreditDate(CreditSelection credit, LocalDate date);
    void validateResponsible(String organizationId, String category, String personId);
    String createItem(String organizationId, String title, long activityId, long actor, String category, CreditSelection credit);
    String createSession(String itemId, long actor, SessionArrangement arrangement);

    record VolunteerWindow(LocalDateTime starts, LocalDateTime ends, String location, String method, List<String> helpers) {}
    boolean validAttendancePeople(String organization,List<String> people);
    void configureVolunteer(String sessionId, VolunteerWindow window);

    record Placement(String sessionId, String personId, String displayName, long registrationId) {}
    void replacePlacements(String itemId,long actor,List<Placement> removed,List<Placement> added);
    void lockCalendars(List<String> persons);

    record CreditSelection(boolean enabled, List<CreditRevisionReference> revisions) {
        public CreditSelection {
            revisions = List.copyOf(revisions);
        }
    }

    /** A missing project means use the item's source category; do not persist an invented project field. */
    record CreditRevisionReference(String planId, String revisionId, String project) {}

    enum AttendanceMode { MANUAL, FIXED, CHECK_IN_OUT }

    /** Service attendance facts shared by standalone scheduling and Activity publication; timestamps are UTC. */
    record SessionArrangement(String title, LocalDate date, AttendanceMode mode, Integer fixedMinutes,
                              LocalDateTime starts, LocalDateTime ends) {
        public SessionArrangement {
            if (mode == AttendanceMode.FIXED && (fixedMinutes == null || fixedMinutes <= 0)) {
                throw invalidArrangement("minutes");
            }
            if (mode == AttendanceMode.CHECK_IN_OUT && (starts == null || ends == null || !ends.isAfter(starts)
                    || !starts.toInstant(ZoneOffset.UTC).atZone(TimeConfig.BUSINESS_ZONE).toLocalDate().equals(date))) {
                throw invalidArrangement("attendanceRule");
            }
        }

        private static ContractProblemException invalidArrangement(String field) {
            return ContractProblemException.validation(new ContractProblemException.Violation(
                    "body", "/" + field, "INVALID_VALUE", "服务请求参数不合法"));
        }
    }
    record AttendanceRule(String mode, Integer minutes, String startsAt, String endsAt) {}

    record SessionView(String sessionId, String title, String date, AttendanceRule attendanceRule,
                       Integer estimatedMinutes, boolean selectable) {}

    List<SessionView> sessionViews(long activityId, boolean selectable);
    boolean creditEnabled(String itemId);
    void assign(String itemId, String sessionId, String person, long registration, long user);
    Map<Long, String> assignedSessions(List<Long> registrations);
    String assigned(long registration);
    void release(long registration);
}
