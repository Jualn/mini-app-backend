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
public interface PointsPlanMapper {
    record Plan(String id, String organization, String name, String status, long version, String latestRevisionId) {}
    record Revision(String id, String planId, LocalDate effectiveFrom, String policy, LocalDateTime publishedAt) {}

    @Select("""
            <script>
            SELECT id, organization_id AS organization, name, status, version, latest_revision_id
            FROM points_plan
            <where>
                <if test="organizations != null">
                    organization_id IN
                    <foreach collection="organizations" item="id" open="(" separator="," close=")">#{id}</foreach>
                </if>
            </where>
            ORDER BY id LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<Plan> plans(@Param("organizations") Set<String> organizations, @Param("offset") int offset,
                     @Param("limit") int limit);

    @Select("""
            <script>
            SELECT id, organization_id AS organization, name, status, version, latest_revision_id
            FROM points_plan WHERE id = #{id}
            <if test="lock">FOR UPDATE</if>
            </script>
            """)
    Plan plan(@Param("id") String id, @Param("lock") boolean lock);

    @Insert("INSERT INTO points_plan (id, organization_id, name) VALUES (#{id}, #{organization}, #{name})")
    void create(@Param("id") String id, @Param("organization") String organization, @Param("name") String name);

    @Update("UPDATE points_plan SET status = 'RETIRED', version = version + 1 WHERE id = #{id} AND status = 'ACTIVE'")
    int retire(String id);

    @Select("""
            SELECT id, plan_id, effective_from, policy, published_at FROM points_plan_revision
            WHERE plan_id = #{plan} AND id = #{revision}
            """)
    Revision revision(@Param("plan") String plan, @Param("revision") String revision);

    @Select("""
            SELECT id, plan_id, effective_from, policy, published_at FROM points_plan_revision
            WHERE plan_id = #{plan} ORDER BY effective_from DESC LIMIT #{limit} OFFSET #{offset}
            """)
    List<Revision> revisions(@Param("plan") String plan, @Param("offset") int offset, @Param("limit") int limit);

    @Select("""
            SELECT id, plan_id, effective_from, policy, published_at FROM points_plan_revision
            WHERE plan_id = #{plan} AND effective_from <= #{through}
            ORDER BY effective_from DESC
            """)
    List<Revision> effectiveThrough(@Param("plan") String plan, @Param("through") LocalDate through);

    @Insert("""
            INSERT INTO points_plan_revision (id, plan_id, effective_from, policy, published_at)
            VALUES (#{id}, #{planId}, #{effectiveFrom}, #{policy}, #{publishedAt})
            """)
    void publish(Revision revision);

    @Update("UPDATE points_plan SET version = version + 1, latest_revision_id = #{revision} WHERE id = #{plan}")
    void advance(@Param("plan") String plan, @Param("revision") String revision);
}
