package cn.jualn.miniapp.module.post.web;

import cn.jualn.miniapp.module.media.model.attachment.AttachmentSummary;
import cn.jualn.miniapp.module.post.model.PostCategory;
import cn.jualn.miniapp.module.post.model.PostTopic;
import cn.jualn.miniapp.module.post.model.PostWritePermission;
import cn.jualn.miniapp.module.user.bo.UserSimpleBO;
import java.time.LocalDateTime;
import java.util.List;
import lombok.Builder;
import lombok.Data;

/**
 * 帖子详情响应。
 */
@Data
@Builder
public class PostDetailResponse {

    private Long id;
    private String postType;
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    private cn.jualn.miniapp.module.post.api.MentorQuestionFacts.Summary qaSummary;
    private PostCategory category;
    private List<PostTopic> topics;
    private PostWritePermission commentPermission;
    private String title;
    private String content;
    private Integer likeCount;
    private Integer commentCount;
    private Integer viewCount;
    private LocalDateTime publishedAt;
    private UserSimpleBO author;
    private List<AttachmentSummary> attachments;
    private Boolean liked;
}
