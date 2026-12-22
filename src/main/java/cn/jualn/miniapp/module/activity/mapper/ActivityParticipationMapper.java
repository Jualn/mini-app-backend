package cn.jualn.miniapp.module.activity.mapper;

import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface ActivityParticipationMapper {
    record Management(long activityId, String organizationId, String visibility, String management,
                      String participationPlan, String unitNames, String itemId) {}
    record UnitRow(long activityId, String visibility, String unitNames) {}
    List<UnitRow> units(@Param("ids") List<Long> ids);

    record Binding(String sessionKey, String sessionId, Integer capacity) {}
    record Registration(long id, long userId) {}

    @Select("""
        SELECT activity_id,organization_id,visibility,management,participation_plan,unit_names,item_id
        FROM activity_management WHERE activity_id=#{id}
        """)
    Management management(long id);
    @Insert("""
        INSERT INTO activity_management(activity_id,organization_id,visibility,management,participation_plan,unit_names)
        VALUES(#{activityId},#{organizationId},#{visibility},#{management},#{participationPlan},#{unitNames}) AS incoming
        ON DUPLICATE KEY UPDATE visibility=incoming.visibility,management=incoming.management,
        participation_plan=incoming.participation_plan,unit_names=incoming.unit_names
        """)
    void save(Management row);
    @Update("UPDATE activity_management SET item_id=#{item} WHERE activity_id=#{activity} AND item_id IS NULL")
    int bind(@Param("activity") long activity,@Param("item") String item);
    @Insert("""
        INSERT INTO activity_session_binding(activity_id,session_key,session_id,capacity)
        VALUES(#{activity},#{key},#{session},#{capacity})
        """)
    void bindSession(@Param("activity") long activity,@Param("key") String key,
                     @Param("session") String session,@Param("capacity") Integer capacity);
    @Select("SELECT session_key,session_id,capacity FROM activity_session_binding WHERE activity_id=#{id} ORDER BY session_key")
    List<Binding> bindings(long id);
    @Select("SELECT id,user_id FROM activity_registration WHERE activity_id=#{id} AND status=1 ORDER BY id")
    List<Registration> registrations(long id);
}
