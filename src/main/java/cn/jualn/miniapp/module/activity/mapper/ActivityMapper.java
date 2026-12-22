package cn.jualn.miniapp.module.activity.mapper;

import cn.jualn.miniapp.module.activity.entity.Activity;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.Collection;
import java.util.List;

/**
 * 活动数据访问层。
 *
 * <p>该类提供活动相关的数据库操作接口，包括基础CRUD和自定义业务查询。</p>
 *
 * @author miniapp
 * @since 2026-04-28
 */
@Mapper
public interface ActivityMapper extends BaseMapper<Activity> {
    /** 已授权详情的只读统计投影，不参与资格判断。 */
    @Select("SELECT COUNT(*) FROM like_record WHERE target_type=2 AND target_id=#{id}")
    int countLikes(@Param("id") long id);

    @Update("""
            UPDATE activity
            SET registration_audience = #{audience,jdbcType=VARCHAR},
                registration_policy_version = registration_policy_version + 1
            WHERE id = #{id} AND registration_policy_version = #{version}
            """)
    int replaceRegistrationAudience(@Param("id") long id, @Param("audience") String audience,
                                    @Param("version") long version);

    @org.apache.ibatis.annotations.Select("SELECT id, title, registration_mode, publish_status, lifecycle_status, contract_version " +
            "FROM activity WHERE id = #{id} AND deleted_at IS NULL")
    Activity selectReminderStatus(@Param("id") Long id);
    Activity lockReminderStatus(@Param("id") Long id);
    @org.apache.ibatis.annotations.Select("SELECT COUNT(*) > 0 FROM activity WHERE id = #{id} AND deleted_at IS NULL AND publish_status = 1")
    boolean existsPublicById(@org.apache.ibatis.annotations.Param("id") Long id);

    cn.jualn.miniapp.module.activity.model.query.ActivityStatistics statistics(@Param("id") long id);
    List<cn.jualn.miniapp.module.activity.model.registration.ActivityRegistrationCandidates.Item> registrationCandidates(
            @Param("q") String q, @Param("offset") long offset, @Param("limit") int limit);
    long countRegistrationCandidates(@Param("q") String q);
    boolean hasRegistrationHistory(@Param("id") long id);
    int recycle(@Param("id") long id, @Param("operator") long operator, @Param("restore") boolean restore);
    int savePublicSummary(@Param("id") long id, @Param("summary") String summary);
    List<Activity> selectRegistrationActivities(@Param("ids") List<Long> ids);

    Activity selectRegistrationActivity(@Param("id") Long id);
    Activity lockRegistrationActivity(@Param("id") Long id);
    List<Activity> publicOptions(@Param("id") Long id, @Param("q") String q,
                                 @Param("campusOnly") boolean campusOnly, @Param("offset") long offset,
                                 @Param("size") int size, @Param("lock") boolean lock);
    long countPublicOptions(@Param("id") Long id, @Param("q") String q, @Param("campusOnly") boolean campusOnly);
    List<Activity> publicStageCandidates(@Param("afterId") long afterId, @Param("limit") int limit,
                                         @Param("campusOnly") boolean campusOnly, @Param("visibility") cn.jualn.miniapp.module.activity.api.ParticipationAudience visibility);

    Activity selectForUpdate(@org.apache.ibatis.annotations.Param("id") Long id);

    /**
     * 根据ID查询活动（不包括已删除的活动）。
     *
     * <p>避免在业务逻辑中重复检查deleted_at字段的null状态，提高查询效率。</p>
     *
     * @param activityId 活动ID
     * @return 活动对象，如果活动不存在或已删除则返回null
     */
    Activity selectByIdNotDeleted(@Param("activityId") Long activityId);

    /**
     * 根据ID和用户ID查询活动（用于权限验证）。
     *
     * <p>一次查询同时获取活动和验证所有权，避免分开调用导致的多次查询和权限检查不一致。</p>
     *
     * @param activityId 活动ID
     * @param userId 用户ID
     * @return 活动对象，如果不存在或所有权不匹配则返回null
     */
    Activity selectByIdAndUserId(@Param("activityId") Long activityId, @Param("userId") Long userId);

    /**
     * 分页查询活动列表。
     *
     * <p>该查询支持状态、分类、关键词、游标分页。复杂动态SQL在XML中实现。</p>
     *
     * @param category 分类，可为空
     * @param keyword 关键词，可为空
     * @param lastId 游标ID，可为空
     * @param limit 查询条数（通常为 pageSize + 1）
     * @return 活动列表
     */
    List<Activity> selectPageActivities(@Param("category") Integer category,
                                        @Param("lifecycleStatus") Integer lifecycleStatus,
                                        @Param("keyword") String keyword,
                                        @Param("lastId") Long lastId,
                                        @Param("campusAudienceOnly") boolean campusAudienceOnly,
                                        @Param("departmentId") String departmentId,
                                        @Param("visibility") cn.jualn.miniapp.module.activity.api.ParticipationAudience visibility,
                                        @Param("limit") Integer limit);

    List<AdminActivityListRow> selectAdminActivityPage(
            @Param("scope") cn.jualn.miniapp.module.activity.model.ActivityAdminScope scope,
            @Param("deleted") boolean deleted,
            @Param("publishStatus") Integer publishStatus,
            @Param("lifecycleStatus") Integer lifecycleStatus,
            @Param("keyword") String keyword,
            @Param("keywordId") Long keywordId,
            @Param("offset") Integer offset,
            @Param("limit") Integer limit);

    long countAdminActivities(
            @Param("scope") cn.jualn.miniapp.module.activity.model.ActivityAdminScope scope,
            @Param("deleted") boolean deleted,
            @Param("publishStatus") Integer publishStatus,
            @Param("lifecycleStatus") Integer lifecycleStatus,
            @Param("keyword") String keyword,
            @Param("keywordId") Long keywordId);

    AdminActivitySummaryRow selectAdminActivitySummary();

    Activity selectAdminActivityById(@Param("activityId") Long activityId);

    int cancelAdminActivity(@Param("activityId") Long activityId, @Param("reason") String reason);

    int publishDirectly(@Param("id") Long id, @Param("formVersion") String formVersion);

    int initializeFormVersionIfAbsent(@Param("id") Long id, @Param("formVersion") String formVersion);

    int takeDownDirectly(@Param("id") Long id);
    int transitionContract(@Param("id") Long id, @Param("version") long version,
            @Param("publishStatus") Integer publishStatus, @Param("lifecycleStatus") Integer lifecycleStatus,
            @Param("publish") boolean publish,
            @Param("formVersion") String formVersion);

    int endAdminActivityEarly(@Param("activityId") Long activityId);

    /**
     * 增加活动点赞数。
     *
     * <p>原子操作，使用SQL直接操作，避免读后写问题。</p>
     *
     * @param activityId 活动ID
     */
    @Update("UPDATE activity SET like_count = IFNULL(like_count, 0) + 1 WHERE id = #{activityId}")
    void increaseLikeCount(@Param("activityId") Long activityId);

    /**
     * 减少活动点赞数（最低为0）。
     *
     * <p>使用CASE语句保证计数不会变为负数。</p>
     *
     * @param activityId 活动ID
     */
    @Update("UPDATE activity SET like_count = IF(IFNULL(like_count, 0) > 0, like_count - 1, 0) WHERE id = #{activityId}")
    void decreaseLikeCount(@Param("activityId") Long activityId);

    /**
     * 增加活动评论数。
     *
     * <p>原子操作，使用SQL直接操作，避免读后写问题。</p>
     *
     * @param activityId 活动ID
     */
    @Update("UPDATE activity SET comment_count = IFNULL(comment_count, 0) + 1 WHERE id = #{activityId}")
    void increaseCommentCount(@Param("activityId") Long activityId);

    /**
     * 减少活动评论数（最低为0）。
     *
     * <p>使用CASE语句保证计数不会变为负数。</p>
     *
     * @param activityId 活动ID
     */
    @Update("UPDATE activity SET comment_count = IF(IFNULL(comment_count, 0) > 0, comment_count - 1, 0) WHERE id = #{activityId}")
    void decreaseCommentCount(@Param("activityId") Long activityId);

    @Update("UPDATE activity SET like_count = #{count} WHERE id = #{activityId} AND deleted_at IS NULL")
    void setLikeCount(@Param("activityId") Long activityId, @Param("count") Long count);

    Long selectViewCountById(@Param("id") Long id);

    List<ActivityViewCountRow> selectViewCountBatch(@Param("ids") Collection<Long> ids);

    int incrementViewCount(@Param("id") Long id, @Param("delta") Long delta);
}
