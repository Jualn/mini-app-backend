package cn.jualn.miniapp.module.points.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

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

    List<Fact> serviceFacts(@Param("plan") String plan, @Param("people") Set<String> people,
                            @Param("origin") String origin, @Param("id") String id, @Param("from") LocalDate from,
                            @Param("through") LocalDate through, @Param("classification") boolean classification);

    String planForEntry(String entry);

    String lockRecord(String record);

    void classify(@Param("id") String id, @Param("plan") String plan, @Param("fact") Fact fact,
                  @Param("project") String project, @Param("actor") long actor, @Param("at") LocalDateTime at,
                  @Param("reason") String reason, @Param("evidence") String evidence);

    Set<String> historicalPlans(String person);
}
