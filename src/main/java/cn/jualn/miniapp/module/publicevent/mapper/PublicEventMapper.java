package cn.jualn.miniapp.module.publicevent.mapper;

import cn.jualn.miniapp.module.publicevent.entity.PublicEvent;
import cn.jualn.miniapp.module.publicevent.service.management.AdminPublicEventQuery;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 考试信息数据访问层。
 *
 * <p>集中承载考试相关SQL，避免在Service中拼装SQL语句。</p>
 *
 * @author miniapp
 * @since 2026-04-28
 */
@Mapper
public interface PublicEventMapper extends BaseMapper<PublicEvent> {
    /** 已授权详情的只读统计投影，不参与资格判断。 */
    @Select("SELECT COUNT(*) FROM like_record WHERE target_type=3 AND target_id=#{id}")
    int countLikes(@Param("id") long id);

    @org.apache.ibatis.annotations.Select("SELECT id, publish_status, lifecycle_status, contract_version " +
            "FROM public_event WHERE id = #{id} AND deleted_at IS NULL")
    PublicEvent selectReminderStatus(@Param("id") Long id);
    @org.apache.ibatis.annotations.Select("SELECT COUNT(*) > 0 FROM public_event WHERE id = #{id} AND deleted_at IS NULL AND publish_status = 1")
    boolean existsPublicById(@org.apache.ibatis.annotations.Param("id") Long id);

    List<HomePublicMatterReminderRow> selectHomePublicMatterReminders(
            @Param("userId") Long userId,
            @Param("evaluatedAt") LocalDateTime evaluatedAt,
            @Param("limit") int limit);

    List<AdminPublicEventRow> selectOperationsPage(
            @Param("query") AdminPublicEventQuery query,
            @Param("offset") long offset, @Param("limit") int limit);
    long countOperationsPage(@Param("query") AdminPublicEventQuery query);
    int saveOperationsFields(@Param("event") PublicEvent event);
    int transitionContract(@Param("id") Long id, @Param("version") long version,
            @Param("publishStatus") int publishStatus, @Param("lifecycleStatus") int lifecycleStatus,
            @Param("publish") boolean publish);

    PublicEvent selectForUpdate(@org.apache.ibatis.annotations.Param("id") Long id);

	/**
	 * 根据ID查询考试信息（排除已删除）。
	 *
	 * @param examId 考试ID
	 * @return 考试信息，不存在或已删除返回null
	 */
	PublicEvent selectByIdNotDeleted(@Param("examId") Long examId);

	/**
	 * 统计考试信息数量（排除已删除）。
	 *
	 * @param examId 考试ID
	 * @return 记录数量
	 */
	Long countByIdNotDeleted(@Param("examId") Long examId);

    /** 公开列表仅查询未删除的已发布事项，状态约束固定在 SQL，不接受历史审核状态或分类。 */
    List<PublicEvent> selectPageExams(@Param("eventType") Integer eventType,
                                      @Param("lifecycleStatus") Integer lifecycleStatus,
                                      @Param("keyword") String keyword,
                                      @Param("lastId") Long lastId,
                                      @Param("limit") Integer limit);

	/**
	 * 增加考试点赞数。
	 *
	 * @param examId 考试ID
	 */
	@Update("UPDATE public_event SET like_count = IFNULL(like_count, 0) + 1 WHERE id = #{examId}")
	void increaseLikeCount(@Param("examId") Long examId);

	/**
	 * 减少考试点赞数（最低为0）。
	 *
	 * @param examId 考试ID
	 */
	@Update("UPDATE public_event SET like_count = IF(IFNULL(like_count, 0) > 0, like_count - 1, 0) WHERE id = #{examId}")
	void decreaseLikeCount(@Param("examId") Long examId);

	/**
	 * 增加考试评论数。
	 *
	 * @param examId 考试ID
	 */
	@Update("UPDATE public_event SET comment_count = IFNULL(comment_count, 0) + 1 WHERE id = #{examId}")
	void increaseCommentCount(@Param("examId") Long examId);

	/**
	 * 减少考试评论数（最低为0）。
	 *
	 * @param examId 考试ID
	 */
	@Update("UPDATE public_event SET comment_count = IF(IFNULL(comment_count, 0) > 0, comment_count - 1, 0) WHERE id = #{examId}")
	void decreaseCommentCount(@Param("examId") Long examId);

	@Update("UPDATE public_event SET like_count = #{count} WHERE id = #{examId} AND deleted_at IS NULL")
	void setLikeCount(@Param("examId") Long examId, @Param("count") Long count);

	Long selectViewCountById(@Param("id") Long id);

	List<PublicEventViewCountRow> selectViewCountBatch(@Param("ids") Collection<Long> ids);

	int incrementViewCount(@Param("id") Long id, @Param("delta") Long delta);
}
