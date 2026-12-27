package cn.jualn.miniapp.module.activity.mapper;

import cn.jualn.miniapp.module.activity.entity.ActivityRegistration;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.util.List;
import java.util.Collection;

@Mapper
public interface ActivityRegistrationMapper extends BaseMapper<ActivityRegistration> {
    record Recruitment(long activityId,boolean paused,boolean limited) {}
    java.util.List<Recruitment> recruitment(@org.apache.ibatis.annotations.Param("ids") java.util.List<Long> ids);

    record FormCounts(long submitted, boolean frozen) {}
    FormCounts formCounts(@Param("id") long id);

    List<ActivityRegistration> pageMine(@Param("user") long user, @Param("status") Integer status,
            @Param("before") java.time.LocalDateTime before, @Param("beforeId") Long beforeId, @Param("limit") int limit);
    List<ActivityRegistration> pageContract(@Param("activityId") Long activityId, @Param("status") Integer status,
            @Param("offset") long offset, @Param("limit") int limit);
    ActivityRegistration findAdminContract(@Param("activityId") Long activityId,
            @Param("registrationId") Long registrationId);
    long countContract(@Param("activityId") Long activityId, @Param("status") Integer status);
    List<SubmittedRegistrationCount> countSubmittedByActivityIds(
            @Param("activityIds") Collection<Long> activityIds);
    List<ActivityRegistration> exportContract(@Param("activityId") Long activityId,
            @Param("status") Integer status);
    int restoreVersioned(@Param("id") Long id, @Param("version") long version, @Param("data") String data,
            @Param("formVersion") String formVersion, @Param("now") java.time.LocalDateTime now);
    int replaceVersioned(@Param("id") Long id, @Param("version") long version, @Param("data") String data,
            @Param("now") java.time.LocalDateTime now);
    @org.apache.ibatis.annotations.Update("""
        UPDATE activity_registration SET contract_version=contract_version+1, updated_at=#{now}
        WHERE id=#{id} AND status=1 AND contract_version=#{version}
        """)
    int touchAvailability(@Param("id") long id, @Param("version") long version,
                          @Param("now") java.time.LocalDateTime now);
    int cancelVersioned(@Param("id") Long id, @Param("version") long version,
            @Param("now") java.time.LocalDateTime now);
    int invalidate(@Param("id") Long id, @Param("operatorId") Long operatorId,
            @Param("reason") String reason, @Param("now") java.time.LocalDateTime now);
}
