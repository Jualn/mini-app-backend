package cn.jualn.miniapp.module.user.mapper;

import cn.jualn.miniapp.common.web.NameRow;

import cn.jualn.miniapp.module.user.bo.UserPublicProfileBO;
import cn.jualn.miniapp.module.user.bo.UserSimpleBO;
import cn.jualn.miniapp.module.user.entity.UserProfile;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Collection;


public interface UserProfileMapper extends BaseMapper<UserProfile> {
    String LEARNING_ACCOUNT = """
            (u.openid IS NOT NULL AND u.openid != '' OR #{webEnabled} AND EXISTS (
                SELECT 1 FROM mobile_web_invitation i
                JOIN person_account_binding b ON b.person_id=i.person_id AND b.user_id=i.user_id
                JOIN person_profile p ON p.id=i.person_id
                WHERE i.user_id=u.id AND i.purpose IN ('PARTY_WEB','MENTOR_WEB') AND i.completed_at IS NULL
                  AND i.revoked_at IS NULL AND i.expires_at>UTC_TIMESTAMP(6) AND p.status='ACTIVE'
                  AND b.status='ACTIVE' AND b.ended_at IS NULL AND b.verification_method IN ('ADMIN_MANUAL','ROSTER_EXACT_MATCH')
                  AND b.source_reference IS NOT NULL AND TRIM(b.source_reference) != ''
            ))
            """;
    @Select("SELECT id,status,ban_reason,ban_expire_at,last_login_at FROM user_profile WHERE id=#{id} AND deleted_at IS NULL FOR UPDATE")
    UserAuthRow lockContentAccount(long id);
    @Select("SELECT session_version FROM user_profile WHERE id=#{userId} AND deleted_at IS NULL")
    Long selectSessionVersion(@Param("userId") long userId);

    @Update("UPDATE user_profile SET session_version=session_version+1 WHERE id=#{userId} AND deleted_at IS NULL")
    int invalidateSessions(@Param("userId") long userId);

    List<NameRow> selectAdminNames(@Param("ids") java.util.Collection<Long> ids);
    @Select({"<script>","SELECT u.id FROM user_profile u WHERE u.status=1 AND u.deleted_at IS NULL AND " + LEARNING_ACCOUNT + " AND u.id IN",
            "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>",
            "ORDER BY id FOR SHARE","</script>"})
    List<Long> selectLearningTaskEligibleForShare(@Param("ids") List<Long> ids, @Param("webEnabled") boolean webEnabled);

    @Select("SELECT u.id FROM user_profile u WHERE u.status=1 AND u.deleted_at IS NULL AND " + LEARNING_ACCOUNT + " ORDER BY u.id")
    List<Long> selectLearningTaskEligibleDirectory(@Param("webEnabled") boolean webEnabled);

    UserProfile selectProfileForUpdate(@Param("userId") Long userId);

    UserAuthRow selectCurrentLoginForShare(@Param("userId") long userId);

    java.time.LocalDateTime selectCurrentUtcTime();

    int updateCheckedProfile(@Param("userId") Long userId, @Param("revision") long revision,
                             @Param("profile") UserProfile profile);

    @Select("SELECT openid FROM user_profile WHERE id = #{id} AND deleted_at IS NULL")
    String selectMiniOpenid(Long id);

    @Update("UPDATE user_profile SET openid=#{openid} WHERE id=#{userId} AND deleted_at IS NULL")
    int replaceMiniOpenid(@Param("userId") long userId, @Param("openid") String openid);

    @Select("SELECT mp_openid FROM user_profile WHERE id = #{id} AND deleted_at IS NULL")
    String selectMpOpenIdById(Long id);

    @Select({"<script>SELECT id FROM user_profile WHERE deleted_at IS NULL AND openid IS NOT NULL AND TRIM(openid) != '' AND id IN",
            "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>"})
    List<Long> selectMiniProgramUserIds(@Param("ids") Collection<Long> ids);

    List<Long> selectOfficialAccountUserIds(@Param("ids") Collection<Long> ids);

    @Select("SELECT id FROM user_profile WHERE mp_openid = #{mpOpenid} AND deleted_at IS NULL ORDER BY id LIMIT 2")
    List<Long> selectIdsByMpOpenid(String mpOpenid);

    @Update("UPDATE user_profile SET mp_openid = #{mpOpenid} " +
            "WHERE id = #{userId} AND deleted_at IS NULL AND (mp_openid IS NULL OR mp_openid = #{mpOpenid})")
    int bindMpOpenidIfUnchanged(@Param("userId") Long userId, @Param("mpOpenid") String mpOpenid);

    @Select("SELECT status FROM user_profile WHERE id = #{id} AND deleted_at IS NULL")
    Integer selectStatusById(Long id);

    @Select("SELECT id, nickname, avatar_url " +
            "FROM user_profile WHERE id = #{userId} AND deleted_at IS NULL")
    UserSimpleBO selectUserSimpleBOById(Long userId);

    List<UserSimpleBO> selectSimpleBatch(List<Long> ids);

    @Select("SELECT id, nickname, avatar_url, background_url, bio, gender,created_at " +
            "FROM user_profile WHERE id = #{id} AND deleted_at IS NULL")
    UserPublicProfileBO selectPublicProfileBOById(Long id);

    @Select("SELECT id, status, ban_reason, ban_expire_at, last_login_at " +
            "FROM user_profile WHERE id = #{userId} AND deleted_at IS NULL")
    UserAuthRow selectUserAuthRowByUserId(Long userId);

    List<AdminUserListRow> selectAdminUserPage(
            @Param("status") Integer status,
            @Param("deactivated") Boolean deactivated,
            @Param("allowedIds") List<Long> allowedIds,
            @Param("excludedIds") List<Long> excludedIds,
            @Param("keyword") String keyword,
            @Param("keywordId") Long keywordId,
            @Param("sort") String sort,
            @Param("lastId") Long lastId,
            @Param("limit") Integer limit);

    AdminUserSummaryRow selectAdminUserSummary();

    AdminUserDetailRow selectAdminUserDetail(@Param("userId") Long userId);

}
