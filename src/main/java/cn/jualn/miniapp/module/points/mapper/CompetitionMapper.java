package cn.jualn.miniapp.module.points.mapper;

import org.apache.ibatis.annotations.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

@Mapper
public interface CompetitionMapper {
    record Claim(String id, String organization, String person, String status, long version,
                 LocalDateTime submittedAt, String representation) {}
    record Record(String id, String edition, String organization, String person, LocalDate occurredOn,
                  long version, String representation) {}
    record Entry(String id, String revisionId, String claimId, String recordId, String organization, String person,
                 LocalDate occurredOn, long version, String recordJson, String decisionJson) {}

    @Select("""
            SELECT EXISTS (SELECT 1 FROM points_competition_claim WHERE organization_id = #{org})
                OR EXISTS (SELECT 1 FROM points_competition_record WHERE organization_id = #{org})
            """)
    boolean hasHistory(String org);

    @Select("SELECT representation FROM points_competition_edition WHERE id = #{id}")
    String edition(String id);

    @Select("SELECT representation FROM points_competition_edition WHERE organization_id = #{org} AND identity_key = #{key}")
    String matchingEdition(@Param("org") String org, @Param("key") String key);

    @Insert("""
            INSERT INTO points_competition_edition (id, organization_id, identity_key, representation)
            VALUES (#{id}, #{org}, #{key}, #{body}) ON DUPLICATE KEY UPDATE id = id
            """)
    void registerEdition(@Param("id") String id, @Param("org") String org, @Param("key") String key, @Param("body") String body);

    @Select("""
            SELECT representation FROM points_competition_edition
            WHERE organization_id = #{org} AND
            (#{keyword,jdbcType=VARCHAR} IS NULL OR LOCATE(#{keyword,jdbcType=VARCHAR}, representation->>'$.name') > 0)
            ORDER BY id LIMIT #{limit} OFFSET #{offset}
            """)
    List<String> editions(@Param("org") String org, @Param("keyword") String keyword,
                          @Param("offset") int offset, @Param("limit") int limit);

    @Select("""
            <script>
            SELECT id, organization_id AS organization, person_id AS person, status, version, submitted_at, representation
            FROM points_competition_claim WHERE id = #{id} <if test="lock">FOR UPDATE</if>
            </script>
            """)
    Claim claim(@Param("id") String id, @Param("lock") boolean lock);

    @Select("""
            <script>
            SELECT id, organization_id AS organization, person_id AS person, status, version, submitted_at, representation
            FROM points_competition_claim
            <where>
              <if test="organizations != null">
                organization_id IN
                <foreach collection="organizations" item="org" open="(" close=")" separator=",">#{org}</foreach>
              </if>
              <if test="person != null">AND person_id = #{person}</if>
            </where>
            ORDER BY submitted_at DESC, id LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<Claim> claims(@Param("organizations") Set<String> organizations, @Param("person") String person,
                       @Param("offset") int offset, @Param("limit") int limit);

    @Insert("""
            INSERT INTO points_competition_claim (id, organization_id, person_id, status, version, submitted_at, representation)
            VALUES (#{id}, #{organization}, #{person}, #{status}, #{version}, #{submittedAt}, #{representation})
            """)
    void insertClaim(Claim claim);

    @Update("""
            UPDATE points_competition_claim SET status = #{status}, version = #{version}, representation = #{representation}
            WHERE id = #{id}
            """)
    void updateClaim(Claim claim);

    @Select("""
            <script>
            SELECT id, edition_id AS edition, organization_id AS organization, person_id AS person, occurred_on, version, representation
            FROM points_competition_record WHERE id = #{id} <if test="lock">FOR UPDATE</if>
            </script>
            """)
    Record record(@Param("id") String id, @Param("lock") boolean lock);

    @Select("""
            SELECT id, edition_id AS edition, organization_id AS organization, person_id AS person, occurred_on, version, representation
            FROM points_competition_record WHERE edition_id = #{edition} AND person_id = #{person} FOR UPDATE
            """)
    Record personEdition(@Param("edition") String edition, @Param("person") String person);

    @Select("SELECT id FROM points_competition_edition WHERE id = #{edition} FOR UPDATE")
    String lockEdition(String edition);

    @Select("""
            <script>
            SELECT id, edition_id AS edition, organization_id AS organization, person_id AS person, occurred_on, version, representation
            FROM points_competition_record
            <where>
              <if test="organizations != null">
                organization_id IN
                <foreach collection="organizations" item="org" open="(" close=")" separator=",">#{org}</foreach>
              </if>
              <if test="person != null">AND person_id = #{person}</if>
              <if test="edition != null">AND edition_id = #{edition}</if>
            </where>
            ORDER BY occurred_on DESC, id LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<Record> records(@Param("organizations") Set<String> organizations, @Param("person") String person,
                         @Param("edition") String edition, @Param("offset") int offset, @Param("limit") int limit);

    @Insert("""
            INSERT INTO points_competition_record (id, edition_id, organization_id, person_id, occurred_on, version, representation)
            VALUES (#{id}, #{edition}, #{organization}, #{person}, #{occurredOn}, #{version}, #{representation})
            """)
    void insertRecord(Record record);

    @Update("UPDATE points_competition_record SET version = #{version}, representation = #{representation} WHERE id = #{id}")
    void updateRecord(Record record);

    @Insert("INSERT INTO points_competition_decision (record_id, version, representation) VALUES (#{id}, #{version}, #{body})")
    void decision(@Param("id") String id, @Param("version") long version, @Param("body") String body);

    @Select("""
            SELECT EXISTS(SELECT 1 FROM points_competition_entry e JOIN points_plan_revision v ON v.id=e.revision_id
             WHERE e.record_id=#{id} AND JSON_UNQUOTE(JSON_EXTRACT(v.policy,'$.settings.awardPeriod'))='UPGRADE_DELTA')
            """)
    boolean deltaPolicy(String id);

    @Select("SELECT representation FROM points_competition_decision WHERE record_id = #{id} ORDER BY version")
    List<String> history(String id);

    @Insert("""
            INSERT INTO points_competition_entry (id, plan_id, revision_id, record_id, claim_id)
            VALUES (#{id}, #{plan}, #{revision}, #{record}, #{claim}) AS incoming
            ON DUPLICATE KEY UPDATE claim_id = incoming.claim_id
            """)
    void link(@Param("id") String id, @Param("plan") String plan, @Param("revision") String revision,
              @Param("record") String record, @Param("claim") String claim);

    @Select("""
            <script>
            SELECT e.id, e.revision_id, e.claim_id, e.record_id, r.organization_id AS organization,
                r.person_id AS person, r.occurred_on, r.version, r.representation AS record_json,
                d.representation AS decision_json
            FROM points_competition_entry e
            JOIN points_competition_record r ON r.id = e.record_id
            JOIN points_competition_decision d ON d.record_id = r.id AND d.version = r.version
            WHERE e.plan_id = #{plan}
              <if test="people != null">
                AND r.person_id IN
                <foreach collection="people" item="person" open="(" separator="," close=")">#{person}</foreach>
              </if>
              <if test="origin != null">AND r.organization_id = #{origin}</if>
              <if test="id != null">AND e.id = #{id}</if>
              <if test="from != null">AND (r.occurred_on &gt;= #{from} OR EXISTS (
                  SELECT 1 FROM points_competition_decision a WHERE a.record_id=r.id
                   AND JSON_UNQUOTE(JSON_EXTRACT(a.representation,'$.awardedOn')) &gt;= #{from}))</if>
              <if test="through != null">AND r.occurred_on &lt;= #{through}</if>
            </script>
            """)
    List<Entry> entries(@Param("plan") String plan, @Param("people") Set<String> people, @Param("origin") String origin,
                        @Param("id") String id, @Param("from") LocalDate from, @Param("through") LocalDate through);

    @Select("""
            SELECT DISTINCT e.plan_id FROM points_competition_entry e JOIN points_competition_record r ON r.id=e.record_id
            WHERE r.person_id=#{person}
            """)
    Set<String> historicalPlans(String person);

    @Update("UPDATE points_competition_claim SET notification_status=#{status} WHERE id=#{claim}")
    void notice(@Param("claim") String claim, @Param("status") String status);
}
