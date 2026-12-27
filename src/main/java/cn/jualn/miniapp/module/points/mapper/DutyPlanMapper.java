package cn.jualn.miniapp.module.points.mapper;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.Session;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.Participant;

@Mapper
public interface DutyPlanMapper {
    record Plan(String id, String organization, String itemId, String status, long version,
                String configuration, LocalDateTime createdAt) {}
    record Occurrence(String planId, LocalDate date, String slotId, LocalDateTime startsAt,
                      LocalDateTime endsAt, String location, String groupName, String people,
                      String status, String exception, String sessionId, boolean occurred, String skipReason) {
        @org.apache.ibatis.annotations.AutomapConstructor
        public Occurrence {}
        public Occurrence(String planId,LocalDate date,String slotId,LocalDateTime startsAt,LocalDateTime endsAt,
                          String location,String groupName,String people,String status,String exception,String sessionId,boolean occurred) {
            this(planId,date,slotId,startsAt,endsAt,location,groupName,people,status,exception,sessionId,occurred,null);
        }
    }
    record AttendanceFact(String sessionId,String method,LocalDateTime endTime,boolean overridden,String helpers) {}
    record Helper(String sessionId,String personId) {}
    List<AttendanceFact> attendanceFacts(@Param("ids") List<String> sessions);
    void removeHelpers(@Param("ids") List<String> sessions);
    void revokeCodes(@Param("ids") List<String> sessions);
    void assignHelpers(@Param("rows") List<Helper> rows);
    void overrideHelpers(@Param("ids") List<String> sessions,@Param("value") boolean value);

    record Preview(String id, String planId, long actor, long expectedVersion, String change,
                   String digest, boolean canApply, LocalDateTime expiresAt) {}

    Plan plan(@Param("id") String id, @Param("lock") boolean lock);
    Long planVersion(@Param("id") String id);
    List<Plan> plans(@Param("organizations") Set<String> organizations, @Param("keyword") String keyword,
            @Param("status") String status, @Param("today") LocalDate today,
            @Param("offset") int offset, @Param("limit") int limit);
    void insertPlan(@Param("plan") Plan plan, @Param("actor") long actor);
    int updatePlan(@Param("plan") Plan plan, @Param("expectedVersion") long expectedVersion);
    List<Occurrence> occurrences(@Param("planId") String planId, @Param("from") LocalDate from,
            @Param("through") LocalDate through, @Param("offset") Integer offset, @Param("limit") Integer limit);
    record OccurrenceRead(String planId, LocalDate date, String slotId, LocalDateTime startsAt,
                          LocalDateTime endsAt, String location, String groupName, String people,
                          String status, String exception, String sessionId, boolean occurred,
                          String recognitionStatus, String skipReason) {
        @org.apache.ibatis.annotations.AutomapConstructor
        public OccurrenceRead {}
        public OccurrenceRead(String planId,LocalDate date,String slotId,LocalDateTime startsAt,LocalDateTime endsAt,
                              String location,String groupName,String people,String status,String exception,String sessionId,
                              boolean occurred,String recognitionStatus) {
            this(planId,date,slotId,startsAt,endsAt,location,groupName,people,status,exception,sessionId,occurred,recognitionStatus,null);
        }
        public Occurrence occurrence() {
            return new Occurrence(planId,date,slotId,startsAt,endsAt,location,groupName,people,status,exception,sessionId,occurred,skipReason);
        }
    }
    List<OccurrenceRead> occurrencePage(@Param("planId") String planId,@Param("itemId") String itemId,
            @Param("organization") String organization,@Param("from") LocalDate from,
            @Param("through") LocalDate through,@Param("recognitionStatus") String recognitionStatus,
            @Param("now") LocalDateTime now,@Param("overdueThrough") LocalDate overdueThrough,
            @Param("afterDate") LocalDate afterDate,@Param("afterStarts") LocalDateTime afterStarts,
            @Param("afterSlot") String afterSlot,@Param("limit") int limit);
    record Workload(String personId, String displayName, long scheduledShiftCount, long scheduledMinutes,
                    long assignedShiftCount, long absentShiftCount, long effectiveShiftCount,
                    long revokedShiftCount, long recognizedMinutes) {}
    record RecognitionSession(LocalDate date, LocalDateTime endsAt, long assignedParticipantCount,
                              long absentParticipantCount, long effectiveParticipantCount,
                              long revokedParticipantCount, long recognizedMinutes) {}
    List<Workload> workloads(@Param("planId") String planId, @Param("itemId") String itemId,
            @Param("organization") String organization, @Param("from") LocalDate from,
            @Param("through") LocalDate through, @Param("keyword") String keyword,@Param("sort") String sort,
            @Param("offset") int offset, @Param("limit") int limit);
    List<RecognitionSession> recognitionSessions(@Param("planId") String planId, @Param("itemId") String itemId,
            @Param("organization") String organization, @Param("from") LocalDate from,
            @Param("through") LocalDate through);
    record ConflictMatch(int requestIndex,long matches,String fingerprint,String planId,String organizationId,
                         String planTitle,String location) {}
    List<ConflictMatch> conflicts(@Param("requests") String requests,@Param("excluded") String excluded);
    record ChangeHistory(String id,String planId,long actor,LocalDateTime changedAt,Long previousVersion,
                         long version,String changeType,String summary) {}
    void insertChangeHistory(ChangeHistory change);
    void putOccurrences(@Param("rows") List<Occurrence> rows);
    void insertSessions(@Param("rows") List<Session> rows, @Param("actor") long actor);
    void insertParticipants(@Param("rows") List<Participant> rows, @Param("actor") long actor);
    void insertSessionFacts(@Param("rows") List<Occurrence> rows);
    void cancelFutureSessions(@Param("ids") List<String> ids);
    Preview preview(String id);
    void insertPreview(Preview preview);
}
