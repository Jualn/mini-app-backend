package cn.jualn.miniapp.module.activity.mapper;

import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface ActivityParticipationMapper {
    record Management(long activityId, String organizationId, String visibility, String management,
                      String participationPlan, String unitNames, String itemId) {}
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
    @Select("""
        SELECT p.session_id FROM service_participant p JOIN activity_session_binding b ON b.session_id=p.session_id
        WHERE p.registration_id=#{registration} AND p.state IN ('ASSIGNED','EFFECTIVE') ORDER BY p.session_id LIMIT 1
        """)
    String assigned(long registration);
    @Update("""
        UPDATE service_participant p JOIN activity_session_binding b ON b.session_id=p.session_id
        SET p.state='REMOVED',p.version=p.version+1
        WHERE p.registration_id=#{registration} AND p.state='ASSIGNED' AND p.check_in_at IS NULL AND p.check_out_at IS NULL
        """)
    void release(long registration);
    @Update("""
        UPDATE service_participant SET state='ASSIGNED',version=version+1,registration_id=#{registration}
        WHERE session_id=#{session} AND person_id=#{person} AND state='REMOVED'
          AND check_in_at IS NULL AND check_out_at IS NULL
        """)
    int restore(@Param("session") String session,@Param("person") String person,@Param("registration") long registration);
}
