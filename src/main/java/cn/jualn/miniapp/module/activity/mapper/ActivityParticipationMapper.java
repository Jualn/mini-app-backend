package cn.jualn.miniapp.module.activity.mapper;

import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface ActivityParticipationMapper {
    record Scheduling(boolean paused,long revision,boolean published) {}
    record Volunteer(long id,long userId,String personId,String displayName,String available,Integer maximum,String draft,long version) {}
    record Slot(String sessionId,String title,Integer capacity,java.time.LocalDateTime starts,java.time.LocalDateTime ends,
                String method,boolean active,int assigned) {}
    record Placement(long registrationId,String sessionId,boolean locked) {}
    record Progress(long activityId,int registered,int attended,int attendance,long minutes,int pending,
                    int assigned,int absent,java.time.LocalDateTime lastClose,
                    boolean paused,boolean drafts,boolean published,boolean multiSession) {}
    record Owner(long activityId,String owner) {}
    List<Progress> progress(@Param("ids") List<Long> ids);
    List<Owner> owners(@Param("ids") List<Long> ids);
    record Conflict(String personId,String sessionId) {}
    record Draft(long registrationId,String sessionIds) {}

    @Select("SELECT recruitment_paused,schedule_revision,schedule_published FROM activity_management WHERE activity_id=#{id}")
    Scheduling scheduling(long id);

    @Select("""
        SELECT r.id,r.user_id,r.volunteer_person_id,p.real_name,r.available_sessions,r.max_sessions,r.draft_sessions,r.contract_version
        FROM activity_registration r LEFT JOIN person_profile p ON p.id=r.volunteer_person_id
        WHERE r.activity_id=#{id} AND r.status=1 ORDER BY r.id LIMIT 501
        """)
    List<Volunteer> volunteers(long id);

    @Select("""
        SELECT b.session_id,s.title,b.capacity,s.service_start,s.service_end,s.attendance_method,s.status='ACTIVE',
            (SELECT COUNT(*) FROM service_participant p WHERE p.session_id=b.session_id AND p.state!='REMOVED')
        FROM activity_session_binding b JOIN service_session s ON b.session_id=s.id
        WHERE b.activity_id=#{id} ORDER BY s.service_start,b.session_id
        """)
    List<Slot> slots(long id);

    @Select("""
        SELECT p.registration_id,p.session_id,(p.state!='ASSIGNED' OR p.check_in_at IS NOT NULL OR p.check_out_at IS NOT NULL)
        FROM activity_session_binding b JOIN service_participant p ON p.session_id=b.session_id
        WHERE b.activity_id=#{id} AND p.state!='REMOVED' AND p.registration_id IS NOT NULL
        ORDER BY p.registration_id,p.session_id
        """)
    List<Placement> placements(long id);

    @Select("SELECT COUNT(*) FROM activity_registration WHERE activity_id=#{id} AND status=1")
    int submitted(long id);
    List<Placement> myPlacements(@Param("ids") List<Long> ids);
    List<Conflict> conflicts(@Param("id") long id,@Param("people") List<String> people);
    int saveDrafts(@Param("id") long id,@Param("rows") List<Draft> rows);
    int markPublished(@Param("id") long id,@Param("changed") List<Long> changed);
    @Update("""
        UPDATE activity_management SET recruitment_paused=#{pause},schedule_revision=schedule_revision+1,
            schedule_actor=#{actor},schedule_published=(schedule_published OR #{publish})
        WHERE activity_id=#{id} AND schedule_revision=#{revision}
        """)
    int saveSchedule(@Param("id") long id,@Param("actor") long actor,@Param("revision") long revision,
                     @Param("pause") boolean pause,@Param("publish") boolean publish);

    @Update("""
        UPDATE activity_registration SET volunteer_person_id=#{person},available_sessions=#{available},
            max_sessions=#{maximum},draft_sessions=#{draft} WHERE id=#{registration} AND status=1
        """)
    void setAvailability(@Param("registration") long registration,@Param("person") String person,
                          @Param("available") String available,@Param("maximum") Integer maximum,@Param("draft") String draft);
    @Select("SELECT draft_sessions FROM activity_registration WHERE id=#{registration}")
    String draft(long registration);

    @Select("SELECT UTC_TIMESTAMP(6)")
    java.time.LocalDateTime utcNow();

    record Management(long activityId, String organizationId, String visibility, String management,
                      String participationPlan, String unitNames, String itemId) {}
    record UnitRow(long activityId, String visibility, String unitNames) {}
    List<UnitRow> units(@Param("ids") List<Long> ids);

    record Binding(String sessionKey, String sessionId, Integer capacity) {}
    record Registration(long id, long userId, String personId, String displayName) {}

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
    List<Registration> registrationCandidates(@Param("activity") long activity, @Param("keyword") String keyword,
                                                @Param("after") Long after, @Param("limit") int limit);
}
