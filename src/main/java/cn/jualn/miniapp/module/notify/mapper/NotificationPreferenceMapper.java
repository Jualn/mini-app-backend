package cn.jualn.miniapp.module.notify.mapper;

import cn.jualn.miniapp.module.notify.entity.NotificationControls;
import cn.jualn.miniapp.module.notify.entity.NotificationPreference;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Collection;

public interface NotificationPreferenceMapper {
    List<NotificationControls> selectControls(@Param("userIds") Collection<Long> userIds);

    @Insert("""
        INSERT INTO notification_controls(user_id, notifications_enabled, wechat_mini_program_enabled)
        VALUES(#{userId}, COALESCE(#{all}, 1), COALESCE(#{wechat}, 1))
        ON DUPLICATE KEY UPDATE notifications_enabled=COALESCE(#{all}, notifications_enabled),
            wechat_mini_program_enabled=COALESCE(#{wechat}, wechat_mini_program_enabled)
        """)
    int updateControls(@Param("userId") long userId, @Param("all") Boolean all, @Param("wechat") Boolean wechat);

    @Select("SELECT user_id, category, channel, enabled, source FROM notification_preference_v1 " +
            "WHERE user_id = #{userId} ORDER BY category, channel")
    List<NotificationPreference> selectByUserId(@Param("userId") long userId);

    List<NotificationPreference> selectByUserIds(@Param("userIds") Collection<Long> userIds);

    @Select("""
        SELECT CASE WHEN c.notifications_enabled=0
            OR (#{channel}='WECHAT_MINI_PROGRAM' AND c.wechat_mini_program_enabled=0)
            THEN 0 ELSE p.enabled END
        FROM (SELECT #{userId} AS user_id) u
        LEFT JOIN notification_controls c ON c.user_id=u.user_id
        LEFT JOIN notification_preference_v1 p ON p.user_id=u.user_id AND p.category=#{category} AND p.channel=#{channel}
        """)
    Boolean selectEnabled(@Param("userId") long userId, @Param("category") String category,
                          @Param("channel") String channel);

    @Insert("INSERT INTO notification_preference_v1(user_id, category, channel, enabled, source) " +
            "VALUES(#{userId}, #{category}, #{channel}, #{enabled}, #{source}) " +
            "ON DUPLICATE KEY UPDATE enabled=VALUES(enabled), source=VALUES(source), updated_at=CURRENT_TIMESTAMP(3)")
    int upsert(@Param("userId") long userId, @Param("category") String category,
               @Param("channel") String channel, @Param("enabled") boolean enabled,
               @Param("source") String source);

    @Delete("DELETE FROM notification_preference_v1 WHERE user_id=#{userId} " +
            "AND category=#{category} AND channel=#{channel}")
    int delete(@Param("userId") long userId, @Param("category") String category,
               @Param("channel") String channel);
}
