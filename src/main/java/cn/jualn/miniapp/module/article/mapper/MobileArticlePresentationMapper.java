package cn.jualn.miniapp.module.article.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

public interface MobileArticlePresentationMapper {
    record Offsets(int viewOffset, int likeOffset) {}
    record CommentTime(long commentId, LocalDateTime displayCreatedAt) {}

    @Select("""
            SELECT view_offset, like_offset FROM mobile_article_presentation WHERE article_id = #{articleId}
            """)
    Offsets offsets(@Param("articleId") long articleId);

    @Select("""
            SELECT p.comment_id, p.display_created_at
            FROM mobile_article_comment_presentation p
            JOIN comment c ON c.id = p.comment_id AND c.target_type = 8 AND c.target_id = p.article_id
            WHERE p.article_id = #{articleId} AND c.status = 1 AND c.audit_status = 1 AND c.deleted_at IS NULL
            ORDER BY p.comment_id
            """)
    List<CommentTime> commentTimes(@Param("articleId") long articleId);
}
