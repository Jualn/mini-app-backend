package cn.jualn.miniapp.module.post.mapper;

import cn.jualn.miniapp.module.post.entity.Post;
import java.util.List;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

public interface MentorQuestionMapper {
    int unknownFiltered(cn.jualn.miniapp.module.post.service.query.PostFeedQuery query);
    record AnswerCount(Long postId, Integer unknownCount, Integer publishedCount) {}

    List<Post> questions(@Param("ids") List<Long> ids);
    List<AnswerCount> answerCounts(@Param("ids") List<Long> ids);

    int unknownAnswers(long id);
    int publicAnswers(long id,String version);
    @Update("UPDATE post SET question_content_locked=TRUE WHERE id=#{id} AND question_version=#{version} AND deleted_at IS NULL AND admin_hidden=FALSE")
    int freeze(long id,String version);
    @Update("UPDATE post SET question_version=#{version} WHERE id=#{id} AND deleted_at IS NULL")
    void version(long id,String version);
}
