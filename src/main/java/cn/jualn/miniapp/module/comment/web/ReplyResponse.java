package cn.jualn.miniapp.module.comment.web;

import cn.jualn.miniapp.module.user.model.UserBrief;
import lombok.Builder;
import lombok.Data;

/**
 * Reply response item.
 */
@Data
@Builder
public class ReplyResponse {
    private Long id;
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) private String kind;
    private cn.jualn.miniapp.module.post.model.PostWritePermission replyPermission;
    private Long parentId;
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    private Long replyToCommentId;
    private String content;
    private Integer likeCount;
    private String createdAt;
    private UserBrief author;
    private UserBrief replyToUser;
    private Boolean liked;
}
