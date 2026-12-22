package cn.jualn.miniapp.module.post.mapper;

import cn.jualn.miniapp.module.post.entity.Post;
import cn.jualn.miniapp.module.post.model.PostSummary;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.util.Collection;
import java.util.List;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

public interface PostMapper extends BaseMapper<Post> {
    @Select("SELECT * FROM post WHERE id=#{id}")
    Post includingDeleted(long id);
    List<PostDiscussionCount> communityCommentCounts(@Param("ids") Collection<Long> ids);
    @Select("SELECT COUNT(*) FROM like_record WHERE target_type=1 AND target_id=#{id}")
    int communityLikeCount(long id);
    @Select("SELECT COUNT(*) FROM share_record WHERE target_type=1 AND target_id=#{id}") int communityShareCount(long id);
    Post lockPost(long id);

    List<Post> pageOrganizedPosts(cn.jualn.miniapp.module.post.mapper.PostPageFilter query);

    int applyEdit(cn.jualn.miniapp.module.post.mapper.PostEditUpdate command);

    int applyManualEdit(cn.jualn.miniapp.module.post.mapper.PostEditUpdate command);

    @Select("SELECT user_id FROM post WHERE id = #{id} AND deleted_at IS NULL")
    Long selectUserIdById(Long id);

    List<PostSummary> selectPostListBatchByIds(@Param("ids") List<Long> ids);

    Long selectViewCountById(@Param("id") Long id);

    List<PostViewCountRow> selectViewCountBatch(@Param("ids") Collection<Long> ids);

    int incrementViewCount(@Param("id") Long id, @Param("delta") Long delta);

    AdminPostStateRow selectAdminStateById(@Param("postId") Long postId);

    int approveAdminReview(@Param("postId") Long postId);

    int rejectAdminReview(@Param("postId") Long postId, @Param("reason") String reason);

    void incrementCommentCount(Long postId);

    void decrementCommentCount(Long postId);

    @Update("UPDATE post SET like_count = #{count} WHERE id = #{postId} AND deleted_at IS NULL")
    void setLikeCount(@Param("postId") Long postId, @Param("count") Long count);
}
