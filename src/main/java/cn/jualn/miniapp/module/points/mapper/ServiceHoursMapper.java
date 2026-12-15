package cn.jualn.miniapp.module.points.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Update;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

@Mapper
public interface ServiceHoursMapper {
    @Select("SELECT person_id FROM points_appeal WHERE id=#{id}")
    String appealOwner(String id);
    record Template(String id, String organization, String plan, long version, String definition) {}
    @Select("SELECT id FROM points_plan_revision WHERE plan_id=#{plan} AND effective_from<=#{through} ORDER BY effective_from DESC")
    List<String> reportRevisions(@Param("plan") String plan, @Param("through") java.time.LocalDate through);
    record ReportCohort(String cohortId, String organizationId, String stageId, int number, LocalDate startsOn) {}
    @Select("SELECT id AS cohort_id,organization_id,stage_id,cohort_number AS number,starts_on FROM party_cohort WHERE id=#{id}")
    ReportCohort reportCohort(String id);
    @Select("""
        SELECT EXISTS(SELECT 1 FROM person_membership WHERE person_id=#{person} AND organization_id=#{org}
            AND valid_from < #{firstEnd} AND (valid_until IS NULL OR valid_until > #{lastStart}))
        """)
    boolean memberDuring(@Param("person") String person,@Param("org") String org,
            @Param("firstEnd") LocalDateTime firstEnd,@Param("lastStart") LocalDateTime lastStart);

    record Profile(Integer admissionYear, String majorClass, String stageId, String cohortId) {}

    @Select("""
        SELECT p.admission_year, r.major_class, x.stage_id, c.id cohort_id FROM person_profile p
        LEFT JOIN person_major_class_registration r ON r.person_id=p.id
        LEFT JOIN person_stage_experience x ON x.person_id=p.id AND x.effective_on<=#{day}
          AND (x.ended_before IS NULL OR x.ended_before>#{day})
        LEFT JOIN party_cohort c ON c.id=x.cohort_id AND c.organization_id=#{org}
        WHERE p.id=#{person}
        """)
    Profile profile(@Param("person") String person, @Param("org") String org, @Param("day") java.time.LocalDate day);

    String TEMPLATE = "SELECT id,organization_id organization,plan_id plan,version,definition FROM points_report_template ";
    @Select(TEMPLATE + "WHERE organization_id=#{org} ORDER BY id")
    List<Template> templates(String org);
    @Select("<script>" + TEMPLATE + "WHERE id=#{id} <if test='lock'>FOR UPDATE</if></script>")
    Template template(@Param("id") String id, @Param("lock") boolean lock);
    @Insert("INSERT INTO points_report_template(id,organization_id,plan_id,version,definition) VALUES(#{id},#{organization},#{plan},#{version},#{definition})")
    void insertTemplate(Template row);
    @Update("UPDATE points_report_template SET version=#{version},definition=#{definition} WHERE id=#{id} AND version=#{version}-1")
    int updateTemplate(Template row);


    @Select("""
        SELECT EXISTS(SELECT 1 FROM activity_session_binding b WHERE b.session_id=#{session}
         AND b.capacity IS NOT NULL AND b.capacity<=(SELECT COUNT(*) FROM service_participant p
           WHERE p.session_id=b.session_id AND p.state IN ('ASSIGNED','EFFECTIVE')))
        """)
    boolean full(String session);

    @Select("""
        SELECT p.session_id FROM service_participant p JOIN activity_session_binding b ON b.session_id=p.session_id
        WHERE p.registration_id=#{registration} AND p.state IN ('ASSIGNED','EFFECTIVE') ORDER BY p.session_id LIMIT 1
        """)
    String assignedActivityRegistration(long registration);
    @Update("""
        UPDATE service_participant p JOIN activity_session_binding b ON b.session_id=p.session_id
        SET p.state='REMOVED',p.version=p.version+1
        WHERE p.registration_id=#{registration} AND p.state='ASSIGNED' AND p.check_in_at IS NULL AND p.check_out_at IS NULL
        """)
    void releaseActivityAssignment(long registration);
    @Update("""
        UPDATE service_participant SET state='ASSIGNED',version=version+1,registration_id=#{registration}
        WHERE session_id=#{session} AND person_id=#{person} AND state='REMOVED'
          AND check_in_at IS NULL AND check_out_at IS NULL
        """)
    int restoreActivityAssignment(@Param("session") String session,@Param("person") String person,@Param("registration") long registration);

    @Select("SELECT EXISTS(SELECT 1 FROM service_participant WHERE session_id=#{session} AND state='ASSIGNED')")
    boolean pendingRecognition(String session);


    @Select("SELECT EXISTS(SELECT 1 FROM activity_management WHERE activity_id=#{activity} AND organization_id=#{org} AND item_id=#{item})")
    boolean managedActivity(@Param("activity") long activity,@Param("org") String org,@Param("item") String item);
    @Select("SELECT JSON_UNQUOTE(JSON_EXTRACT(participation_plan,'$.allocation')) FROM activity_management WHERE item_id=#{item}")
    String allocation(String item);

    @Select("SELECT EXISTS(SELECT 1 FROM activity_management WHERE activity_id=#{id} AND organization_id IS NOT NULL)")
    boolean ownedActivity(long id);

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
    record ReportRow(int position, String representation, String sources) {}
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

    @Select("SELECT credit FROM service_item WHERE id=#{id}")
    String credit(String id);
    @Select("SELECT credit_version FROM service_item WHERE id=#{id}")
    long creditVersion(String id);
    @Update("UPDATE service_item SET credit=#{credit},credit_version=credit_version+1 WHERE id=#{id}")
    void setCredit(@Param("id") String id,@Param("credit") String credit);
    @Select("""
        SELECT v.plan_id,v.id revision_id,p.organization_id organization,p.name,v.effective_from,v.policy,p.status
        FROM points_plan_revision v JOIN points_plan p ON p.id=v.plan_id WHERE v.id=#{revision}
        """)
    CreditRule creditRule(String revision);
    @Select("""
        SELECT v.plan_id,v.id revision_id,p.organization_id organization,p.name,v.effective_from,v.policy,p.status
        FROM points_plan_revision v JOIN points_plan p ON p.id=v.plan_id
        WHERE p.organization_id=#{org} AND p.status='ACTIVE' AND v.effective_from<=#{day}
        ORDER BY p.name,p.id,v.effective_from DESC
        """)
    List<CreditRule> creditOptions(@Param("org") String org,@Param("day") LocalDate day);
    @Select("""
        SELECT r.id,r.person_id person,s.occurred_from AS `day`,s.occurred_through through,r.state,r.version,
               p.source,p.registration_id,p.version participant_version,r.minutes
        FROM service_session s JOIN service_record r ON r.session_id=s.id
        JOIN service_participant p ON p.session_id=s.id AND p.person_id=r.person_id
        WHERE s.item_id=#{item} ORDER BY r.id FOR UPDATE
        """)
    List<CreditFact> creditFacts(String item);
    @Select("""
        SELECT e.plan_id,e.revision_id,e.project,e.record_id FROM points_service_entry e
        JOIN service_record r ON r.id=e.record_id JOIN service_session s ON s.id=r.session_id
        WHERE s.item_id=#{item} AND e.active=1 ORDER BY e.plan_id,e.revision_id,e.record_id
        """)
    List<CreditBinding> bindings(String item);
    @Select("""
        SELECT id FROM points_report WHERE organization_id=#{org}
          AND JSON_UNQUOTE(JSON_EXTRACT(specification,'$.criteria.planId'))=#{plan}
          AND JSON_UNQUOTE(JSON_EXTRACT(specification,'$.criteria.period.from'))<=#{through}
          AND JSON_UNQUOTE(JSON_EXTRACT(specification,'$.criteria.period.through'))>=#{day} ORDER BY id
        """)
    List<String> affectedReports(@Param("org") String org,@Param("plan") String plan,
                                 @Param("day") LocalDate day,@Param("through") LocalDate through);
    @Update("""
        UPDATE points_service_entry e JOIN service_record r ON r.id=e.record_id
        JOIN service_session s ON s.id=r.session_id SET e.active=0,e.binding_version=e.binding_version+1
        WHERE s.item_id=#{item} AND e.active=1
        """)
    void deactivateCredit(String item);
    @Insert("""
        INSERT INTO points_service_entry(id,plan_id,revision_id,record_id,project)
        VALUES(UUID(),#{planId},#{revisionId},#{recordId},#{project}) AS incoming
        ON DUPLICATE KEY UPDATE revision_id=incoming.revision_id,project=incoming.project,
          active=1,binding_version=binding_version+1
        """)
    void bindCredit(CreditBinding row);
    @Insert("""
        INSERT INTO service_credit_preview(id,item_id,actor,proposal,impact,evidence_digest,expires_at)
        VALUES(#{id},#{itemId},#{actor},#{proposal},#{impact},#{evidenceDigest},#{expiresAt})
        """)
    void previewCredit(CreditPreview row);
    @Select("""
        SELECT id,item_id,actor,proposal,impact,evidence_digest,expires_at,applied_at
        FROM service_credit_preview WHERE id=#{id} FOR UPDATE
        """)
    CreditPreview creditPreview(String id);
    @Update("UPDATE service_credit_preview SET applied_at=#{now} WHERE id=#{id} AND applied_at IS NULL AND expires_at>#{now}")
    int applyCredit(@Param("id") String id,@Param("now") LocalDateTime now);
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
