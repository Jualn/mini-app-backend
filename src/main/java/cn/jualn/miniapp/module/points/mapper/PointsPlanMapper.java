package cn.jualn.miniapp.module.points.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

@Mapper
public interface PointsPlanMapper {
    record Plan(String id, String organization, String name, String status, long version, String latestRevisionId) {}
    record Revision(String id, String planId, LocalDate effectiveFrom, String policy, LocalDateTime publishedAt) {}
    record EffectivePlanRevision(String planId, String organization, String planName, String revisionId,
                                 LocalDate effectiveFrom, String policy, LocalDateTime publishedAt) {}

    List<EffectivePlanRevision> currentLearningCandidates(@Param("organization") String organization,
            @Param("through") LocalDate through, @Param("offset") int offset, @Param("limit") int limit);

    List<Plan> plans(@Param("organizations") Set<String> organizations, @Param("offset") int offset,
                     @Param("limit") int limit);

    Plan plan(@Param("id") String id, @Param("lock") boolean lock);

    void create(@Param("id") String id, @Param("organization") String organization, @Param("name") String name);

    int retire(String id);

    Revision revision(@Param("plan") String plan, @Param("revision") String revision);

    List<Revision> revisions(@Param("plan") String plan, @Param("offset") int offset, @Param("limit") int limit);

    List<Revision> effectiveThrough(@Param("plan") String plan, @Param("through") LocalDate through);

    void publish(Revision revision);

    void advance(@Param("plan") String plan, @Param("revision") String revision);
}
