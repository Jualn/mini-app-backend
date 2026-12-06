package cn.jualn.miniapp.module.points.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

@Mapper
public interface ServiceHoursMapper {
    record Item(String id, String organization, String category, String title, Long activityId,
                String status, LocalDateTime createdAt) {}
    record Session(String id, String itemId, String title, LocalDate from, LocalDate through,
                   String ordinal, String mode, Integer fixedMinutes, LocalDateTime starts, LocalDateTime ends,
                   String status) {}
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
                        LocalDate through, String state) {}
    record Report(String organization, String recordBasis, String specification) {}
    record Proposal(String id, String person, String organization, long user, String binding, String membership,
                    String status, LocalDateTime submittedAt, String submission, String resolution, String name) {}
    record ImportBatch(String id, String organization, String format, long version, String status,
                       LocalDateTime expires, int count) {}
    record ImportRow(String id, String representation, byte[] student, boolean manuallyMatched,
                     String verificationReference, Long verifiedBy, LocalDateTime verifiedAt) {}
    record ReportRow(int position, String representation) {}
    record PositionedImportRow(int position, ImportRow row) {}

    LocalDateTime now();
    Item item(@Param("id") String id, @Param("lock") boolean lock);
    List<Item> items(@Param("organizations") Set<String> organizations, @Param("category") String category,
                     @Param("offset") int offset, @Param("limit") int limit);
    void insertItem(@Param("item") Item item, @Param("actor") long actor);
    void cancelItem(String id);

    Session session(@Param("id") String id, @Param("lock") boolean lock);
    List<Session> sessions(@Param("itemId") String itemId, @Param("offset") int offset, @Param("limit") int limit);
    void insertSession(@Param("session") Session session, @Param("actor") long actor);
    void cancelSession(String id);

    Participant participant(@Param("session") String session, @Param("person") String person);
    List<Participant> participants(@Param("session") String session, @Param("offset") int offset, @Param("limit") int limit);
    List<Participant> assignments(@Param("person") String person, @Param("offset") int offset, @Param("limit") int limit);
    void insertParticipant(@Param("row") Participant row, @Param("actor") long actor);
    int changeParticipation(@Param("row") Participant row, @Param("state") String state,
                            @Param("checkIn") LocalDateTime checkIn, @Param("checkOut") LocalDateTime checkOut);
    void absence(@Param("row") Participant row, @Param("actor") long actor, @Param("time") LocalDateTime time,
                 @Param("reason") String reason);

    Recognition record(String id);
    List<Recognition> records(@Param("filter") RecordFilter filter, @Param("offset") Integer offset, @Param("limit") Integer limit);
    List<Recognition> reportRecords(@Param("people") List<String> people, @Param("organization") String organization,
                                    @Param("from") LocalDate from, @Param("through") LocalDate through);
    boolean hasRelatedFact(@Param("organization") String organization, @Param("category") String category,
                           @Param("title") String title, @Param("from") LocalDate from, @Param("through") LocalDate through,
                           @Param("ordinal") String ordinal, @Param("person") String person,
                           @Param("excludedSession") String excludedSession);
    void recognize(@Param("id") String id, @Param("row") Participant row, @Param("source") String source,
                   @Param("minutes") int minutes, @Param("rule") String rule, @Param("now") LocalDateTime now);
    int changeRecord(@Param("row") Recognition row, @Param("state") String state, @Param("minutes") Integer minutes);
    void revision(@Param("recordId") String recordId, @Param("row") Revision row);
    List<Revision> revisions(String id);

    void insertReport(@Param("id") String id, @Param("organization") String organization, @Param("basis") String basis,
                      @Param("actor") long actor, @Param("metadata") String metadata);
    void insertReportRows(@Param("id") String id, @Param("rows") List<ReportRow> rows);
    Report report(String id);
    List<String> reportRows(@Param("report") String report, @Param("offset") Integer offset, @Param("limit") Integer limit);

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
