package cn.jualn.miniapp.module.points.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

@Mapper
public interface PointsLearningMapper {
    record Entry(String id, String planId, String revisionId, String organizationId, String personId, long taskId,
                 long assignmentId, long submissionId, LocalDate scopeFrom, LocalDate scopeThrough, String state,
                 String reasonCode, String statusText, LocalDateTime postedAt, LocalDateTime updatedAt, long version,
                 String title, String changeReason, String project, LocalDate creditedOn) {}

    @Insert("""
            INSERT INTO points_learning_entry (id, plan_id, revision_id, organization_id, person_id, task_id,
                assignment_id, submission_id, scope_from, scope_through, state, reason_code, status_text, posted_at, updated_at, project, credited_on)
            VALUES (#{id}, #{planId}, #{revisionId}, #{organizationId}, #{personId}, #{taskId}, #{assignmentId},
                #{submissionId}, #{scopeFrom}, #{scopeThrough}, #{state}, #{reasonCode}, #{statusText},
                #{postedAt,jdbcType=TIMESTAMP}, #{updatedAt}, #{project}, #{creditedOn}) AS incoming
            ON DUPLICATE KEY UPDATE project=incoming.project, credited_on=incoming.credited_on, submission_id = incoming.submission_id, state = incoming.state,
                revision_id = incoming.revision_id, scope_from = incoming.scope_from, scope_through = incoming.scope_through,
                reason_code = incoming.reason_code, status_text = incoming.status_text,
                posted_at = COALESCE(points_learning_entry.posted_at, incoming.posted_at),
                updated_at = incoming.updated_at, version = points_learning_entry.version + 1
            """)
    void update(Entry entry);

    @Select("""
            <script>
            SELECT e.id, e.plan_id, e.revision_id, e.organization_id, e.person_id, e.task_id, e.assignment_id,
                e.submission_id, e.scope_from, e.scope_through, e.state, e.reason_code, e.status_text,
                e.posted_at, e.updated_at, e.version, t.title, e.change_reason, e.project, e.credited_on
            FROM points_learning_entry e JOIN learning_task t ON t.id = e.task_id
            WHERE e.plan_id = #{plan}
              <if test="people != null">
                AND e.person_id IN
                <foreach collection="people" item="person" open="(" separator="," close=")">#{person}</foreach>
              </if>
              <if test="origin != null">AND e.organization_id = #{origin}</if>
              <if test="id != null">AND e.id = #{id}</if>
              <if test="assignment != null">AND e.assignment_id = #{assignment}</if>
              <if test="from != null">AND COALESCE(e.credited_on,e.scope_through) &gt;= #{from}</if>
              <if test="through != null">AND COALESCE(e.credited_on,e.scope_from) &lt;= #{through}</if>
            ORDER BY e.scope_from DESC, e.id
            </script>
            """)
    List<Entry> facts(@Param("plan") String plan, @Param("people") Set<String> people, @Param("origin") String origin,
                      @Param("id") String id, @Param("assignment") Long assignment, @Param("from") LocalDate from,
                      @Param("through") LocalDate through);

    @Update("""
            UPDATE points_learning_entry SET state = 'REVOKED', reason_code = 'INVALIDATED', status_text = '任务积分已撤回',
                updated_at = #{at}, change_reason = #{reason}, version = version + 1
            WHERE plan_id = #{plan} AND assignment_id = #{assignment} AND state <> 'REVOKED'
            """)
    void revoke(@Param("plan") String plan, @Param("assignment") long assignment, @Param("reason") String reason,
                @Param("at") LocalDateTime at);

    @Select("SELECT DISTINCT plan_id FROM points_learning_entry WHERE person_id = #{person}")
    Set<String> historicalPlans(String person);
}
