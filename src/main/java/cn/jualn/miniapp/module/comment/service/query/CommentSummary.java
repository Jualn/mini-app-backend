package cn.jualn.miniapp.module.comment.service.query;

import cn.jualn.miniapp.module.user.bo.UserSimpleBO;
import java.util.List;
import lombok.Builder;
import lombok.Data;

/**
 * Comment read facts; HTTP formatting belongs to the controller boundary.
 */
@Data
@Builder
public class CommentSummary {
    private Long id;
    private String kind;
    private cn.jualn.miniapp.module.post.api.MentorQuestionFacts.Attribution mentorAnswer;
    private cn.jualn.miniapp.module.post.model.PostWritePermission replyPermission;
    private String content;
    private String imageUrl;
    private Integer likeCount;
    private Integer replyCount;
    private java.time.LocalDateTime createdAt;
    private UserSimpleBO author;
    private List<ReplySummary> previewReplies;
    private Boolean liked;
}
