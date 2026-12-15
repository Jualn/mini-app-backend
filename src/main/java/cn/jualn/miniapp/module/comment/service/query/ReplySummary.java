package cn.jualn.miniapp.module.comment.service.query;

import cn.jualn.miniapp.module.user.bo.UserSimpleBO;
import lombok.Builder;
import lombok.Data;

/**
 * Reply read facts; HTTP formatting belongs to the controller boundary.
 */
@Data
@Builder
public class ReplySummary {
    private Long id;
    private String kind;
    private cn.jualn.miniapp.module.post.model.PostWritePermission replyPermission;
    private Long parentId;
    private Long replyToCommentId;
    private String content;
    private Integer likeCount;
    private java.time.LocalDateTime createdAt;
    private UserSimpleBO author;
    private UserSimpleBO replyToUser;
    private Boolean liked;
}
