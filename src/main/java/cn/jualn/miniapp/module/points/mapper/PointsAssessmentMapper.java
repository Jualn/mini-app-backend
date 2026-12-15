package cn.jualn.miniapp.module.points.mapper;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface PointsAssessmentMapper {
    record Assessment(String id, String organization, String report, String status, long version,
                      String representation, LocalDateTime updatedAt) {}
    record Notice(String id, String assessment, String report, LocalDateTime startsAt, LocalDateTime endsAt,
                  LocalDateTime withdrawnAt, String publication) {}
    record Appeal(String id, String organization, String person, long submittedUserId, LocalDateTime submittedAt,
                  String noticeId, String targetDigest, String status, long version, String representation) {}
    String ASSESSMENT = "SELECT id,organization_id organization,report_id report,status,version,representation,updated_at FROM points_assessment ";
    @Select(ASSESSMENT + "WHERE organization_id=#{org} ORDER BY updated_at DESC,id")
    List<Assessment> assessments(String org);
    @Select(ASSESSMENT + "WHERE JSON_EXTRACT(representation,'$.releaseToPerson')=TRUE ORDER BY updated_at DESC,id")
    List<Assessment> results();
    @Select("<script>" + ASSESSMENT + "WHERE id=#{id} <if test='lock'>FOR UPDATE</if></script>")
    Assessment assessment(@Param("id") String id, @Param("lock") boolean lock);
    @Insert("""
        INSERT INTO points_assessment(id,organization_id,report_id,status,version,representation,updated_at)
        VALUES(#{id},#{organization},#{report},#{status},#{version},#{representation},#{updatedAt})
        """)
    void insertAssessment(Assessment row);
    @Update("""
        UPDATE points_assessment SET report_id=#{report},status=#{status},version=#{version},
        representation=#{representation},updated_at=#{updatedAt} WHERE id=#{id} AND version=#{version}-1
        """)
    int updateAssessment(Assessment row);

    String NOTICE = "SELECT id,assessment_id assessment,report_id report,starts_at,ends_at,withdrawn_at,publication FROM points_notice ";
    @Select(NOTICE + "WHERE id=#{id}")
    Notice notice(String id);
    @Select(NOTICE + "WHERE withdrawn_at IS NULL AND starts_at<=#{now} AND ends_at>#{now} ORDER BY starts_at DESC,id")
    List<Notice> active(LocalDateTime now);
    @Insert("""
        INSERT INTO points_notice(id,assessment_id,report_id,starts_at,ends_at,publication)
        VALUES(#{id},#{assessment},#{report},#{startsAt},#{endsAt},#{publication})
        """)
    void publish(Notice row);
    @Update("UPDATE points_notice SET withdrawn_at=#{now} WHERE id=#{id} AND withdrawn_at IS NULL")
    int withdraw(@Param("id") String id, @Param("now") LocalDateTime now);

    String APPEAL = "SELECT id,organization_id organization,person_id person,submitted_user_id,submitted_at,notice_id,target_digest,status,version,representation FROM points_appeal ";
    @Select(APPEAL + "WHERE person_id=#{person} ORDER BY submitted_at DESC,id")
    List<Appeal> mine(String person);
    @Select(APPEAL + "WHERE organization_id=#{org} ORDER BY submitted_at DESC,id")
    List<Appeal> appeals(String org);
    @Select("<script>" + APPEAL + "WHERE id=#{id} <if test='lock'>FOR UPDATE</if></script>")
    Appeal appeal(@Param("id") String id, @Param("lock") boolean lock);
    @Insert("""
        INSERT INTO points_appeal(id,organization_id,person_id,submitted_user_id,submitted_at,notice_id,
            target_digest,status,version,representation)
        VALUES(#{id},#{organization},#{person},#{submittedUserId},#{submittedAt},#{noticeId},
            #{targetDigest},#{status},#{version},#{representation})
        """)
    void insertAppeal(Appeal row);
    @Update("UPDATE points_appeal SET status=#{status},version=#{version},representation=#{representation} WHERE id=#{id} AND version=#{version}-1")
    int updateAppeal(Appeal row);
    @Select("""
        SELECT COUNT(*) FROM points_appeal a JOIN points_assessment b ON b.organization_id=a.organization_id
        WHERE b.id=#{id} AND a.open_slot=1 AND
            (EXISTS(SELECT 1 FROM points_notice n WHERE n.id=a.notice_id AND n.assessment_id=b.id)
             OR (a.notice_id IS NULL AND EXISTS(SELECT 1 FROM points_report_row r WHERE r.report_id=b.report_id
             AND JSON_CONTAINS(r.sources,JSON_OBJECT('entryId',JSON_UNQUOTE(JSON_EXTRACT(a.representation,'$.request.entryId')))))))

        """)
    long outstanding(String id);

    // A notice identifies its assessment directly. An entry must occur in that person's frozen row.
    @Select("""
        SELECT DISTINCT participant.actor_id
          FROM points_appeal a
          JOIN points_assessment b ON b.organization_id=a.organization_id
          JOIN JSON_TABLE(b.representation,'$.history[*]' COLUMNS(
              actor_id BIGINT PATH '$.actorId' ERROR ON EMPTY ERROR ON ERROR
          )) AS participant ON TRUE
         WHERE a.id=#{appeal} AND (
            EXISTS(SELECT 1 FROM points_notice n WHERE n.id=a.notice_id AND n.assessment_id=b.id)
            OR (a.notice_id IS NULL AND EXISTS(
                SELECT 1 FROM points_report_row r WHERE r.report_id=b.report_id
                  AND JSON_UNQUOTE(JSON_EXTRACT(r.representation,'$.personId'))=a.person_id
                  AND JSON_CONTAINS(r.sources,JSON_OBJECT('entryId',JSON_UNQUOTE(JSON_EXTRACT(a.representation,'$.request.entryId'))))
            )))
         ORDER BY participant.actor_id
        """)
    List<Long> affectedHandlers(String appeal);

    @Insert("""
        INSERT INTO points_appeal_notification(source_key,appeal_id,decision_version,recipient_user_id,outcome)
        VALUES(#{key},#{appeal},#{version},#{user},#{outcome})
        """)
    void planNotification(@Param("key") String key,@Param("appeal") String appeal,@Param("version") long version,
                          @Param("user") Long user,@Param("outcome") String outcome);

    @Select("SELECT outcome FROM points_appeal_notification WHERE source_key=#{key} FOR UPDATE")
    String notificationOutcome(String key);

    @Update("""
        UPDATE points_appeal_notification SET outcome=#{outcome},notification_id=#{notification}
        WHERE source_key=#{key} AND outcome='PENDING'
        """)
    int finishNotification(@Param("key") String key,@Param("outcome") String outcome,@Param("notification") Long notification);


    @Select("""
        SELECT COUNT(*) FROM points_report_row r
        JOIN service_participant p ON p.person_id=JSON_UNQUOTE(JSON_EXTRACT(r.representation,'$.personId'))
        JOIN service_session s ON s.id=p.session_id JOIN service_item i ON i.id=s.item_id
        WHERE r.report_id=#{report} AND i.organization_id=#{org} AND p.state='ASSIGNED'
        AND s.status='ACTIVE' AND i.status='ACTIVE' AND s.occurred_from<=#{through} AND s.occurred_through>=#{from}
        AND JSON_CONTAINS(i.credit,JSON_OBJECT('planId',#{plan}),'$.revisions')
        """)
    long recognition(@Param("report") String report,@Param("org") String org,@Param("plan") String plan,
                     @Param("from") LocalDate from,@Param("through") LocalDate through);

    @Select("""
        SELECT COUNT(*) FROM points_report_row r
        JOIN points_competition_claim c ON c.person_id=JSON_UNQUOTE(JSON_EXTRACT(r.representation,'$.personId'))
        WHERE r.report_id=#{report} AND c.organization_id=#{org} AND c.status='PENDING'
          AND JSON_UNQUOTE(JSON_EXTRACT(c.representation,'$.submission.plan.planId'))=#{plan}
          AND COALESCE(JSON_UNQUOTE(JSON_EXTRACT(c.representation,'$.submission.occurredOn')),#{from}) BETWEEN #{from} AND #{through}
        """)
    long applications(@Param("report") String report,@Param("org") String org,@Param("plan") String plan,
                      @Param("from") LocalDate from,@Param("through") LocalDate through);

    @Select("""
        SELECT r.sources FROM points_report_row r JOIN points_notice n ON n.report_id=r.report_id
        WHERE n.id=#{notice} AND JSON_UNQUOTE(JSON_EXTRACT(r.representation,'$.personId'))=#{person}
        """)
    String evidence(@Param("notice") String notice,@Param("person") String person);

    @Insert("""
        INSERT INTO points_appeal_decision(appeal_id,version,actor,decided_at,decision)
        VALUES(#{id},#{version},#{actor},#{now},#{decision})
        """)
    void audit(@Param("id") String id,@Param("version") long version,@Param("actor") long actor,
               @Param("now") LocalDateTime now,@Param("decision") String decision);
}
