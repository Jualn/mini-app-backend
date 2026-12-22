package cn.jualn.miniapp.module.points.mapper;

import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.Profile;
import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** Report inputs, reusable criteria and frozen report rows. */
@Mapper
public interface PointsReportMapper {
    record Template(String id, String organization, String plan, long version, String definition) {}
    record ReportCohort(String cohortId, String organizationId, String stageId, int number, LocalDate startsOn) {}
    List<ReportCohort> reportCohorts(@Param("ids") List<String> ids);

    record ReportProfile(String personId, Integer admissionYear, String majorClass, String stageId, String cohortId) {
        public Profile profile() {
            // The single-row projection returns null when all four selected columns are null.
            return Profile.of(admissionYear, majorClass, stageId, cohortId);
        }
    }

    List<ReportProfile> reportProfiles(@Param("ids") List<String> ids, @Param("org") String org,
                                       @Param("day") LocalDate day);

    List<Template> templates(@Param("org") String org, @Param("after") String after, @Param("limit") int limit);
    Template template(@Param("id") String id, @Param("lock") boolean lock);
    void insertTemplate(Template row);
    int updateTemplate(Template row);

    record Report(String organization, String recordBasis, String specification) {}

    record ReportRow(int position, String representation, String sources) {}

    void insertReport(@Param("id") String id, @Param("organization") String organization, @Param("basis") String basis,
                      @Param("actor") long actor, @Param("metadata") String metadata);
    void insertReportRows(@Param("id") String id, @Param("rows") List<ReportRow> rows);
    Report report(String id);
    List<String> reportRows(@Param("report") String report, @Param("offset") Integer offset, @Param("limit") Integer limit);
}
