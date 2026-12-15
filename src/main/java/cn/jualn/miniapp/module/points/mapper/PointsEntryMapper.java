package cn.jualn.miniapp.module.points.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

@Mapper
public interface PointsEntryMapper {
    record Fact(String id, String revisionId, String personId, String organizationId, String project,
                String recordId, String sessionId, Long activityId, String title, LocalDate from, LocalDate through,
                String state, Integer minutes, long version, LocalDateTime recognizedAt,
                LocalDateTime changedAt, String changeReason, Integer previousMinutes,
                String classificationId, String classifiedProject, String classificationReason, LocalDateTime classifiedAt) {}

    default List<Fact> service(String plan, Set<String> people, String origin, String id, LocalDate from, LocalDate through) {
        return serviceFacts(plan, people, origin, id, from, through, false);
    }

    default List<Fact> classificationFacts(String plan, String origin, LocalDate from, LocalDate through) {
        return serviceFacts(plan, null, origin, null, from, through, true);
    }

    @Select("""
            <script>
            SELECT e.id, e.revision_id, r.person_id, i.organization_id, COALESCE(e.project,i.category) AS project,
                r.id AS record_id, r.session_id, i.activity_id, i.title, s.occurred_from AS `from`,
                s.occurred_through AS through, r.state, r.minutes, r.version, r.recognized_at,
                latest.acted_at AS changed_at, IF(r.version > 1, latest.reason, NULL) AS change_reason,
                previous.minutes AS previous_minutes, c.id AS classification_id,
                c.project AS classified_project, c.reason AS classification_reason, c.decided_at AS classified_at
            FROM points_service_entry e
            JOIN service_record r ON r.id = e.record_id
            JOIN service_session s ON s.id = r.session_id
            JOIN service_item i ON i.id = s.item_id
            JOIN service_record_revision latest ON latest.record_id = r.id AND latest.version = r.version
            LEFT JOIN service_record_revision previous ON previous.record_id = r.id AND previous.version = r.version - 1
            LEFT JOIN points_classification_decision c ON c.plan_id = e.plan_id AND c.person_id = r.person_id
              AND c.activity_id = i.activity_id AND c.occurred_from = s.occurred_from AND c.occurred_through = s.occurred_through
            WHERE e.active=1 AND e.plan_id = #{plan}
              <if test="classification">AND i.activity_id IS NOT NULL</if>
              <if test="people != null">
                AND r.person_id IN
                <foreach collection="people" item="person" open="(" separator="," close=")">#{person}</foreach>
              </if>
              <if test="origin != null">AND i.organization_id = #{origin}</if>
              <if test="id != null">AND e.id = #{id}</if>
              <if test="from != null">AND s.occurred_through &gt;= #{from}</if>
              <if test="through != null">AND s.occurred_from &lt;= #{through}</if>
            ORDER BY s.occurred_from DESC, e.id
            </script>
            """)
    List<Fact> serviceFacts(@Param("plan") String plan, @Param("people") Set<String> people,
                            @Param("origin") String origin, @Param("id") String id, @Param("from") LocalDate from,
                            @Param("through") LocalDate through, @Param("classification") boolean classification);

    @Select("SELECT plan_id FROM points_service_entry WHERE active=1 AND id = #{entry}")
    String planForEntry(String entry);

    @Select("SELECT id FROM service_record WHERE id = #{record} FOR UPDATE")
    String lockRecord(String record);

    @Insert("""
            INSERT INTO points_classification_decision (id, plan_id, person_id, activity_id, occurred_from,
                occurred_through, project, actor_user_id, decided_at, reason, evidence)
            VALUES (#{id}, #{plan}, #{fact.personId}, #{fact.activityId}, #{fact.from}, #{fact.through},
                #{project}, #{actor}, #{at}, #{reason}, #{evidence})
            """)
    void classify(@Param("id") String id, @Param("plan") String plan, @Param("fact") Fact fact,
                  @Param("project") String project, @Param("actor") long actor, @Param("at") LocalDateTime at,
                  @Param("reason") String reason, @Param("evidence") String evidence);

    @Select("""
            SELECT DISTINCT e.plan_id FROM points_service_entry e JOIN service_record r ON r.id = e.record_id
            WHERE e.active=1 AND r.person_id = #{person}
            """)
    Set<String> historicalPlans(String person);
}
