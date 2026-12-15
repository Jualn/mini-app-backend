package cn.jualn.miniapp.module.comment.service.community;

import cn.jualn.miniapp.module.post.service.community.CommunityPost.Notice;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record CommentSubmission(Long id,Long postId,@JsonInclude(JsonInclude.Include.ALWAYS) Long parentId,
        OffsetDateTime acceptedAt,String visibility,String safety,List<String> availableActions,Notice notice) { }
