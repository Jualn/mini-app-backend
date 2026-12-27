package cn.jualn.miniapp.module.points.mapper;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** Bounded, current-plan read projections; actual attendance and recognition remain in service facts. */
@Mapper
public interface DutyPlanReadMapper {
    record PersonOccurrence(LocalDate date, String slotId, String sessionId, LocalDateTime startsAt,
            LocalDateTime endsAt, String location, String groupName, String exception, String itemId,
            String attendanceMode, Integer fixedMinutes, LocalDateTime attendanceStartsAt, LocalDateTime attendanceEndsAt,
            String name, String source, Long registrationId,
            String participationState, LocalDateTime checkIn, LocalDateTime checkOut, long version,
            String recordId, String recordState, Integer recognizedMinutes,String attendanceMethod) {}

    List<PersonOccurrence> personOccurrences(@Param("planId") String planId, @Param("itemId") String itemId,
            @Param("organization") String organization, @Param("personId") String personId,
            @Param("from") LocalDate from, @Param("through") LocalDate through,
            @Param("participationState") String participationState, @Param("attendanceIssue") String attendanceIssue,
            @Param("now") LocalDateTime now, @Param("afterDate") LocalDate afterDate,
            @Param("afterStarts") LocalDateTime afterStarts, @Param("afterSlot") String afterSlot,
            @Param("limit") int limit, @Param("recordReadable") boolean recordReadable);

    record CrossOccurrence(String planId, String planTitle, String planStatus, LocalDate date,
            String slotId, LocalDateTime startsAt, LocalDateTime endsAt, String location, String groupName,
            String people, String status, String exception, String sessionId, boolean occurred,
            String skipReason, String recognitionStatus, Integer recognitionWorkdays, boolean creditInvalid) {}

    List<CrossOccurrence> crossOccurrences(@Param("organization") String organization,
            @Param("planId") String planId, @Param("personId") String personId,
            @Param("from") LocalDate from, @Param("through") LocalDate through,
            @Param("status") String status, @Param("recognitionStatus") String recognitionStatus,
            @Param("now") LocalDateTime now, @Param("today") LocalDate today,
            @Param("afterDate") LocalDate afterDate, @Param("afterStarts") LocalDateTime afterStarts,
            @Param("afterPlan") String afterPlan, @Param("afterSlot") String afterSlot, @Param("limit") int limit);

    record ChangeHistory(String id, long actorUserId, LocalDateTime changedAt, Long previousVersion,
            long version, String changeType, String summary) {}

    List<ChangeHistory> changes(@Param("planId") String planId, @Param("afterTime") LocalDateTime afterTime,
            @Param("afterId") String afterId, @Param("limit") int limit);
}
