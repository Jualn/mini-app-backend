package cn.jualn.miniapp.module.points.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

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

    void update(Entry entry);

    List<Entry> facts(@Param("plan") String plan, @Param("people") Set<String> people, @Param("origin") String origin,
                      @Param("id") String id, @Param("assignment") Long assignment, @Param("from") LocalDate from,
                      @Param("through") LocalDate through);

    void revoke(@Param("plan") String plan, @Param("assignment") long assignment, @Param("reason") String reason,
                @Param("at") LocalDateTime at);

    Set<String> historicalPlans(String person);
}
