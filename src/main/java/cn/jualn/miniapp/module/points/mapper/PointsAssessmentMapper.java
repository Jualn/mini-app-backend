package cn.jualn.miniapp.module.points.mapper;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface PointsAssessmentMapper {
    record Assessment(String id, String organization, String report, String status, long version,
                      String representation, LocalDateTime updatedAt) {}
    record Notice(String id, String assessment, String report, LocalDateTime startsAt, LocalDateTime endsAt,
                  LocalDateTime withdrawnAt, String publication) {}
    record Appeal(String id, String organization, String person, long submittedUserId, LocalDateTime submittedAt,
                  String noticeId, String targetDigest, String status, long version, String representation) {}
    List<Assessment> assessments(String org);
    List<Assessment> results();
    Assessment assessment(@Param("id") String id, @Param("lock") boolean lock);
    void insertAssessment(Assessment row);
    int updateAssessment(Assessment row);

    Notice notice(String id);
    List<Notice> active(LocalDateTime now);
    void publish(Notice row);
    int withdraw(@Param("id") String id, @Param("now") LocalDateTime now);

    List<Appeal> mine(String person);
    List<Appeal> appeals(String org);
    Appeal appeal(@Param("id") String id, @Param("lock") boolean lock);
    void insertAppeal(Appeal row);
    int updateAppeal(Appeal row);
    long outstanding(String id);

    // A notice identifies its assessment directly. An entry must occur in that person's frozen row.
    List<Long> affectedHandlers(String appeal);

    void planNotification(@Param("key") String key,@Param("appeal") String appeal,@Param("version") long version,
                          @Param("user") Long user,@Param("outcome") String outcome);

    String notificationOutcome(String key);

    int finishNotification(@Param("key") String key,@Param("outcome") String outcome,@Param("notification") Long notification);

    long recognition(@Param("report") String report,@Param("org") String org,@Param("plan") String plan,
                     @Param("from") LocalDate from,@Param("through") LocalDate through);

    long applications(@Param("report") String report,@Param("org") String org,@Param("plan") String plan,
                      @Param("from") LocalDate from,@Param("through") LocalDate through);

    String evidence(@Param("notice") String notice,@Param("person") String person);

    void audit(@Param("id") String id,@Param("version") long version,@Param("actor") long actor,
               @Param("now") LocalDateTime now,@Param("decision") String decision);
}
