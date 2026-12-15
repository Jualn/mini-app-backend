package cn.jualn.miniapp.module.comment.web;

import cn.jualn.miniapp.module.user.bo.UserSimpleBO;
import java.util.List;
import lombok.Builder;
import lombok.Data;

/**
 * Comment response item.
 */
@Data
@Builder
public class CommentResponse {
    private Long id;
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) private String kind;
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) private cn.jualn.miniapp.module.post.api.MentorQuestionFacts.Attribution mentorAnswer;
    private cn.jualn.miniapp.module.post.model.PostWritePermission replyPermission;
    private String content;
    private String imageUrl;
    private Integer likeCount;
    private Integer replyCount;
    private String createdAt;
    private UserSimpleBO author;
    private List<ReplyResponse> previewReplies;
    private Boolean liked;
}
