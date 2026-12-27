package cn.jualn.miniapp.module.content.service.query;

import cn.jualn.miniapp.module.content.model.ManagementTarget;
import cn.jualn.miniapp.module.post.api.CommunityLifecycle;
import cn.jualn.miniapp.module.post.api.MentorQuestionFacts;
import cn.jualn.miniapp.module.post.model.PostCategory;
import cn.jualn.miniapp.module.post.model.PostTopic;
import cn.jualn.miniapp.module.post.service.growth.GrowthRecord;
import java.time.LocalDateTime;
import java.util.List;
import lombok.Data;

@Data
public class AdminContentItem {
    private ManagementTarget managementTarget;
    private Long id;
    private GrowthRecord.Link growthRecord;
    private PostOrganization postOrganization;
    private CommunityLifecycle communityLifecycle;
    private MentorQuestionFacts.Summary qaSummary;
    private CommentContext commentContext;
    private String type;
    private String title;
    private String contentPreview;
    private String authorName;
    private Long authorId;
    private String status;
    private String auditStatus;
    private Boolean pinned;
    private Boolean featured;
    private Long reportCount;
    private Long viewCount;
    private Long likeCount;
    private Long commentCount;
    private Long shareCount;
    private LocalDateTime publishedAt;
    private LocalDateTime updatedAt;
    private List<String> availableActions;

    public record CommentContext(String targetKind, String level, String targetId, String targetTitle,
                                 String targetContentPreview, String parentCommentId,
                                 String parentContentPreview, String parentAuthorName) {}

    public record PostOrganization(String postType, PostCategory category, List<PostTopic> topics) {}
}
