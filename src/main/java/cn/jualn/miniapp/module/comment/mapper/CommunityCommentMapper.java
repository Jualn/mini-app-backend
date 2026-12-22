package cn.jualn.miniapp.module.comment.mapper;

import cn.jualn.miniapp.module.comment.entity.Comment;
import cn.jualn.miniapp.module.post.api.PostManagementRecord;
import java.util.List;
import org.apache.ibatis.annotations.*;

public interface CommunityCommentMapper {
    @Update("UPDATE comment SET first_published_at=COALESCE(first_published_at,NOW(6)) WHERE id=#{id} AND status=1 AND (mentor_attribution IS NOT NULL OR NULLIF(TRIM(mentor_evidence),'') IS NOT NULL)")
    void firstPublished(long id);
    @Insert("INSERT INTO comment_management_history(comment_id,operator_id,action,reason,created_at) VALUES(#{id},#{actor},#{action},#{reason},NOW(6))")
    void history(long id,long actor,String action,String reason);
    @Select("SELECT id,operator_id,action,reason,0 AS revision,created_at FROM comment_management_history WHERE comment_id=#{id} ORDER BY id DESC")
    List<PostManagementRecord> historyFor(long id);

    /** Raw facts for restore hints only; no logical-delete filtering or write authorization. */
    record RestoreFact(long id, Integer targetType, Long targetId, Long parentId,
                       Integer status, Integer auditStatus, Long postId, String postType,
                       boolean provenTakeDown) {}
    List<RestoreFact> restoreFacts(@Param("ids") List<Long> ids);

    @Update("UPDATE comment SET submission_notice=#{notice} WHERE id=#{id} AND first_published_at IS NULL")
    void notice(long id,String notice);
    @Select("SELECT * FROM comment WHERE id=#{id}") Comment get(long id);
    @Select("SELECT * FROM comment WHERE id=#{id} FOR UPDATE") Comment lock(long id);
    List<Comment> roots(long post,Long after,int size);
    List<Comment> replies(@Param("post") long post, @Param("root") long root,
                          @Param("after") Long after, @Param("size") int size);
    long replyCount(@Param("post") long post, @Param("root") long root);

    record ReplyCount(long rootId, long total) {}
    List<ReplyCount> replyCounts(@Param("post") long post, @Param("roots") List<Long> roots);
    List<Comment> previews(@Param("post") long post, @Param("roots") List<Long> roots, @Param("size") int size);
    List<Comment> replyTargets(@Param("post") long post, @Param("ids") List<Long> ids);

    @lombok.Getter
    @lombok.Setter
    class PersonalRow {
        private Long id;
        private Comment comment;
        private String postType;
        private boolean visibleNode;
    }

    List<PersonalRow> mine(long actor,Long after,int size,String postType);
}
