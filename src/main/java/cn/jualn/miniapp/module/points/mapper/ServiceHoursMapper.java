package cn.jualn.miniapp.module.points.mapper;

import cn.jualn.miniapp.module.points.api.ServiceAttendancePolicy;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

@Mapper
public interface ServiceHoursMapper {
    String appealOwner(String id);
    void lockCalendars(@Param("persons") List<String> persons);
    int removePlacements(@Param("item") String item, @Param("rows") List<cn.jualn.miniapp.module.points.api.ActivityServiceParticipation.Placement> rows);
    void putPlacements(@Param("item") String item, @Param("rows") List<cn.jualn.miniapp.module.points.api.ActivityServiceParticipation.Placement> rows,
                       @Param("actor") long actor);
    int countPlacements(@Param("item") String item,@Param("rows") List<cn.jualn.miniapp.module.points.api.ActivityServiceParticipation.Placement> rows);

    @org.apache.ibatis.annotations.Update("""
        UPDATE service_session SET roster_source='VOLUNTEER_SCHEDULE',attendance_method=#{method}, service_start=#{starts}, service_end=#{ends},
        service_location=#{location} WHERE id=#{session}
        """)
    void configureVolunteer(@Param("session") String session,@Param("method") String method,
                            @Param("starts") LocalDateTime starts,@Param("ends") LocalDateTime ends,
                            @Param("location") String location);
    @org.apache.ibatis.annotations.Insert("""
        INSERT INTO service_attendance_helper(session_id,person_id) VALUES(#{session},#{person})
        """)
    void addHelper(@Param("session") String session,@Param("person") String person);

    record AttendanceScope(String category,String rosterSource,Set<String> organizations) {}
    record Site(String sessionId, String organizationId, String title, LocalDateTime startsAt, LocalDateTime endsAt,
                String attendanceMethod, String category) {}
    List<Site> attendanceSites(@Param("person") String person, @Param("scopes") List<AttendanceScope> scopes,
                               @Param("helpers") Set<String> helpers, @Param("from") LocalDate from,
                               @Param("through") LocalDate through, @Param("session") String session,
                               @Param("offset") int offset,@Param("limit") int limit);
    record ScanRow(String personId,String displayName,LocalDateTime checkIn,LocalDateTime checkOut) {}
    @org.apache.ibatis.annotations.Select("""
        SELECT person_id,display_name,check_in_at,check_out_at FROM service_participant
        WHERE session_id=#{session} AND state!='REMOVED' ORDER BY person_id LIMIT #{limit} OFFSET #{offset}
        """)
    List<ScanRow> attendanceRoster(@Param("session") String session,@Param("offset") int offset,@Param("limit") int limit);

    @org.apache.ibatis.annotations.Delete("DELETE FROM service_attendance_code WHERE session_id=#{session}")
    int closeCode(String session);

    @org.apache.ibatis.annotations.Insert("""
        INSERT INTO service_attendance_code(session_id,event_type,token_digest,issuer_user_id,expires_at)
        VALUES(#{session},#{event},#{digest},#{issuer},#{expires})
        """)
    void issueCode(@Param("session") String session,@Param("event") String event,@Param("digest") byte[] digest,
                   @Param("issuer") long issuer,@Param("expires") LocalDateTime expires);

    @org.apache.ibatis.annotations.Select("""
        SELECT issuer_user_id FROM service_attendance_code
         WHERE session_id=#{session} AND event_type=#{event} AND token_digest=#{digest} AND expires_at>#{now}
        """)
    Long currentIssuer(@Param("session") String session,@Param("event") String event,@Param("digest") byte[] digest,
                        @Param("now") LocalDateTime now);

    boolean memberDuring(@Param("person") String person,@Param("org") String org,
            @Param("firstEnd") LocalDateTime firstEnd,@Param("lastStart") LocalDateTime lastStart);

    record Profile(Integer admissionYear, String majorClass, String stageId, String cohortId) {
        public static Profile of(Integer year, String majorClass, String stage, String cohort) {
            return year == null && majorClass == null && stage == null && cohort == null
                    ? null : new Profile(year, majorClass, stage, cohort);
        }
    }

    record EligibilityKey(String person, String organization, LocalDate day, LocalDateTime firstEnd,
                          LocalDateTime lastStart, String session) {}
    record EligibilityRow(int position, Integer admissionYear, String majorClass, String stageId, String cohortId,
                          boolean member, String participantId, String source, Long registrationId) {
        public Profile profile() { return Profile.of(admissionYear, majorClass, stageId, cohortId); }
    }
    List<EligibilityRow> eligibility(@Param("keys") List<EligibilityKey> keys);

    Profile profile(@Param("person") String person, @Param("org") String org, @Param("day") java.time.LocalDate day);

    record ActivitySession(String id, String title, LocalDate from, String mode, Integer fixedMinutes,
                           LocalDateTime starts, LocalDateTime ends, boolean selectable) {}
    List<ActivitySession> activitySessions(@Param("activity") long activity, @Param("selectable") boolean selectable);

    boolean full(String session);
    Long remainingCapacity(String session);
    List<String> existingParticipantIds(@Param("session") String session, @Param("persons") List<String> persons);

    String assignedActivityRegistration(long registration);

    record Assignment(long registrationId, String sessionId) {}
    List<Assignment> assignedRegistrations(@Param("ids") List<Long> ids);
    boolean practiceRoster(@Param("activity") long activity,@Param("org") String organization,
                           @Param("item") String itemId,@Param("session") String sessionId);
    List<Long> rosterRegistrations(@Param("session") String session,@Param("ids") List<Long> ids);
    boolean occurredActivityAssignment(long registration);
    void releaseActivityAssignment(long registration);
    int restoreActivityAssignment(@Param("session") String session,@Param("person") String person,@Param("registration") long registration);

    boolean pendingRecognition(String session);
    record AttendanceSummary(String sessionId, String method, long participantCount,
            long pendingRecognitionCount, long effectiveCount, long absentCount, long revokedCount,
            long checkedInCount, long checkedOutCount, long attendanceIssueCount) {}

    List<AttendanceSummary> attendanceSummaries(@Param("organization") String organization,
            @Param("sessionIds") List<String> sessionIds, @Param("now") LocalDateTime now);

    record SessionRecognitionFact(String sessionId,LocalDateTime dutyEnds,boolean pending) {}
    List<SessionRecognitionFact> sessionRecognitionFacts(@Param("ids") List<String> ids);

    boolean managedActivity(@Param("activity") long activity,@Param("org") String org,@Param("item") String item);
    String allocation(String item);
    String activityAllocation(String item);
    boolean managedDutyItem(String itemId);

    record DutySchedule(LocalDateTime starts, LocalDateTime ends, String location) {}
    DutySchedule dutySchedule(String sessionId);

    boolean ownedActivity(long id);

    record Item(String id, String organization, String category, String title, Long activityId,
                String status, LocalDateTime createdAt) {}
    record Session(String id, String itemId, String title, LocalDate from, LocalDate through,
                   String ordinal, String mode, Integer fixedMinutes, LocalDateTime starts, LocalDateTime ends,
                   String status, String attendanceMethod, String rosterSource) {
        @org.apache.ibatis.annotations.AutomapConstructor
        public Session {}
        public Session(String id, String itemId, String title, LocalDate from, LocalDate through, String ordinal,
                       String mode, Integer fixedMinutes, LocalDateTime starts, LocalDateTime ends, String status) {
            this(id,itemId,title,from,through,ordinal,mode,fixedMinutes,starts,ends,status,null,"DIRECT");
        }
        public String method() {
            return attendanceMethod!=null ? attendanceMethod : "CHECK_IN_OUT".equals(mode) ? "SELF" : "MANUAL";
        }
        public boolean checksOut() { return ServiceAttendancePolicy.checksOut(method()); }
        public boolean qr() { return ServiceAttendancePolicy.qr(method()); }
        public LocalDateTime recognitionAvailableAt() {
            return ServiceAttendancePolicy.availableAt(method(),ends);
        }
    }
    record Participant(String sessionId, String personId, String name, String source, Long registrationId, String state,
                       LocalDateTime checkIn, LocalDateTime checkOut, long version, String recordId) {}
    record Recognition(String id, String sessionId, String personId, String itemId, String itemTitle, String name,
                       String organization, String category, LocalDate from, LocalDate through, String ordinal,
                       String source, String state, Integer minutes, long version, String ruleVersion,
                       LocalDateTime recognizedAt) {}
    record Revision(long version, String action, long actor, LocalDateTime at, Integer minutes, String reason,
                    String proposalId, String importId) {}
    record Command(String fingerprint, String response) {}
    record RecordFilter(Set<String> organizations, String person, String session, String category, LocalDate from,
                        LocalDate through, String state, String item) {
        public RecordFilter(Set<String> organizations, String person, String session, String category,
                            LocalDate from, LocalDate through, String state) {
            this(organizations, person, session, category, from, through, state, null);
        }
    }

    record Proposal(String id, String person, String organization, long user, String binding, String membership,
                    String status, LocalDateTime submittedAt, String submission, String resolution, String name) {}
    record ImportBatch(String id, String organization, String format, long version, String status,
                       LocalDateTime expires, int count) {}
    record ImportRow(String id, String representation, byte[] student, boolean manuallyMatched,
                     String verificationReference, Long verifiedBy, LocalDateTime verifiedAt) {}

    record PositionedImportRow(int position, ImportRow row) {}

    LocalDateTime now();
    Item item(@Param("id") String id, @Param("lock") boolean lock);
    record ItemScope(String category, Set<String> organizations) {}
    record ListedItem(String id, String organization, String category, String title, Long activityId,
                      String status, LocalDateTime createdAt, String credit, String activityAllocation) {
        public Item item() { return new Item(id, organization, category, title, activityId, status, createdAt); }
    }
    record ItemRevision(String itemId, String planId, String revisionId, String project) {}
    List<ItemRevision> itemRevisions(@Param("ids") List<String> ids);
    List<ListedItem> items(@Param("scopes") List<ItemScope> scopes, @Param("source") String source,
                     @Param("offset") int offset, @Param("limit") int limit);
    void insertItem(@Param("item") Item item, @Param("actor") long actor);
    void cancelItem(String id);

    Session session(@Param("id") String id, @Param("lock") boolean lock);
    List<Session> sessions(@Param("itemId") String itemId, @Param("offset") int offset, @Param("limit") int limit);
    void insertSession(@Param("session") Session session, @Param("actor") long actor);
    void cancelSession(String id);

    Participant participant(@Param("session") String session, @Param("person") String person);
    List<Participant> filteredParticipants(@Param("session") String session,@Param("offset") int offset,
                                          @Param("limit") int limit,@Param("exception") boolean exception,@Param("now") LocalDateTime now);
    List<Participant> participants(@Param("session") String session, @Param("offset") int offset, @Param("limit") int limit);
    record AssignmentRow(String sessionId, String personId, String name, String source, Long registrationId,
                         String state, LocalDateTime checkIn, LocalDateTime checkOut, long version, String recordId,
                         String itemId, String sessionTitle, LocalDate from, LocalDate through, String ordinal,
                         String mode, Integer fixedMinutes, LocalDateTime starts, LocalDateTime ends, String sessionStatus,
                         String organization, String category, String itemTitle, Long activityId, String itemStatus,
                         LocalDateTime createdAt, String activityAllocation, LocalDateTime dutyStarts,
                         LocalDateTime dutyEnds, String dutyLocation, String attendanceMethod,String rosterSource) {
        public DutySchedule dutySchedule() {
            return dutyStarts == null ? null : new DutySchedule(dutyStarts, dutyEnds, dutyLocation);
        }
        public Participant participant() {
            return new Participant(sessionId, personId, name, source, registrationId, state, checkIn, checkOut, version, recordId);
        }
        public Session session() {
            return new Session(sessionId, itemId, sessionTitle, from, through, ordinal, mode, fixedMinutes, starts, ends, sessionStatus, attendanceMethod,rosterSource);
        }
        public Item item() {
            return new Item(itemId, organization, category, itemTitle, activityId, itemStatus, createdAt);
        }
    }
    List<AssignmentRow> assignments(@Param("person") String person, @Param("schedule") String schedule,
                                     @Param("day") LocalDate day, @Param("offset") int offset, @Param("limit") int limit);
    void insertParticipant(@Param("row") Participant row, @Param("actor") long actor);
    int restoreParticipant(@Param("row") Participant row, @Param("source") String source,
                           @Param("registration") Long registration, @Param("actor") long actor);
    int changeParticipation(@Param("row") Participant row, @Param("state") String state,
                            @Param("checkIn") LocalDateTime checkIn, @Param("checkOut") LocalDateTime checkOut);
    void absence(@Param("row") Participant row, @Param("actor") long actor, @Param("time") LocalDateTime time,
                 @Param("reason") String reason, @Param("overdueReason") String overdueReason);

    Recognition record(String id);
    List<Recognition> records(@Param("filter") RecordFilter filter, @Param("offset") Integer offset, @Param("limit") Integer limit);
    boolean hasRelatedFact(@Param("organization") String organization, @Param("category") String category,
                           @Param("title") String title, @Param("from") LocalDate from, @Param("through") LocalDate through,
                           @Param("ordinal") String ordinal, @Param("person") String person,
                           @Param("excludedSession") String excludedSession);
    void recognize(@Param("id") String id, @Param("row") Participant row, @Param("source") String source,
                   @Param("minutes") Integer minutes, @Param("rule") String rule, @Param("now") LocalDateTime now);
    record CreditPreview(String id, String itemId, long actor, String proposal, String impact, String evidenceDigest,
                         LocalDateTime expiresAt, LocalDateTime appliedAt) {}
    record CreditRule(String planId, String revisionId, String organization, String name, LocalDate effectiveFrom,
                      String policy, String status) {}
    record CreditFact(String id, String person, LocalDate day, LocalDate through, String state, long version,
                      String source, Long registrationId, long participantVersion, Integer minutes) {}
    record CreditBinding(String planId, String revisionId, String project, String recordId) {}

    String credit(String id);
    long creditVersion(String id);
    void setCredit(@Param("id") String id,@Param("credit") String credit);
    CreditRule creditRule(String revision);
    List<CreditRule> boundCreditRules(@Param("org") String org, @Param("revisions") List<String> revisions);
    List<CreditRule> creditOptions(@Param("org") String org,@Param("day") LocalDate day);
    List<CreditFact> creditFacts(String item);
    List<CreditBinding> bindings(String item);
    record CreditPeriod(LocalDate day, LocalDate through) {}
    List<String> affectedReports(@Param("org") String org, @Param("plans") List<String> plans,
                                 @Param("periods") List<CreditPeriod> periods);
    void deactivateCredit(String item);
    void bindCredits(@Param("rows") List<CreditBinding> rows);
    void previewCredit(CreditPreview row);
    CreditPreview creditPreview(String id);
    int applyCredit(@Param("id") String id,@Param("now") LocalDateTime now);
    int changeRecord(@Param("row") Recognition row, @Param("state") String state, @Param("minutes") Integer minutes);
    void revision(@Param("recordId") String recordId, @Param("row") Revision row, @Param("overdueReason") String overdueReason);
    List<Revision> revisions(String id);

    Proposal proposal(@Param("id") String id, @Param("lock") boolean lock);
    List<Proposal> proposals(@Param("organizations") Set<String> organizations, @Param("person") String person,
                             @Param("status") String status, @Param("offset") int offset, @Param("limit") int limit);
    void insertProposal(@Param("row") Proposal row, @Param("target") String target);
    int finishProposal(@Param("id") String id, @Param("status") String status, @Param("resolution") String resolution);
    void proposalNotification(@Param("id") String id, @Param("outcome") String outcome);

    void insertImport(@Param("batch") ImportBatch batch, @Param("actor") long actor);
    void insertImportRows(@Param("id") String id, @Param("rows") List<PositionedImportRow> rows);
    ImportBatch importBatch(@Param("id") String id, @Param("lock") boolean lock);
    List<ImportRow> importRows(@Param("id") String id, @Param("offset") int offset, @Param("limit") int limit);
    List<ImportRow> selectedImportRows(@Param("batch") String batch, @Param("ids") List<String> ids);
    ImportRow importRow(@Param("batch") String batch, @Param("row") String row);
    void updateImportRow(@Param("batch") String batch, @Param("row") ImportRow row);
    int updateImport(@Param("batch") ImportBatch batch, @Param("status") String status);
    String sourceRecord(String fingerprint);
    void importSource(@Param("fingerprint") String fingerprint, @Param("record") String record, @Param("batch") String batch,
                      @Param("row") String row);

    void claim(@Param("actor") long actor, @Param("actorType") String actorType, @Param("operation") String operation,
               @Param("target") String target, @Param("key") String key, @Param("fingerprint") String fingerprint);
    Command lockReceipt(@Param("actor") long actor, @Param("actorType") String actorType, @Param("operation") String operation,
                        @Param("target") String target, @Param("key") String key);
    void receipt(@Param("actor") long actor, @Param("actorType") String actorType, @Param("operation") String operation,
                 @Param("target") String target, @Param("key") String key, @Param("response") String response);
}
