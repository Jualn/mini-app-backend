package cn.jualn.miniapp.module.post.model;

import cn.jualn.miniapp.module.media.model.attachment.AttachmentSummary;
import cn.jualn.miniapp.module.user.bo.UserSimpleBO;
import java.time.LocalDateTime;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 已合并作者、互动和媒体事实的帖子详情。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PostDetail {

    private Boolean liked;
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
}
