package cn.jualn.miniapp.module.content.web;

import cn.jualn.miniapp.module.content.service.query.AdminContentItem;
import cn.jualn.miniapp.module.post.api.CommunityLifecycle;
import cn.jualn.miniapp.module.post.api.MentorQuestionFacts;
import cn.jualn.miniapp.module.post.service.growth.GrowthRecord;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalDateTime;
import java.util.List;
import lombok.Data;

@Data
public class AdminContentItemResponse {
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private ManagementTarget managementTarget;
    public record ManagementTarget(String namespace, BusinessTarget businessTarget) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record BusinessTarget(String type, String organizationId) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private GrowthRecord.Link growthRecord;
    private String id;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private AdminContentItem.PostOrganization postOrganization;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private CommunityLifecycle communityLifecycle;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private MentorQuestionFacts.Summary qaSummary;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private CommentContext commentContext;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CommentContext(String targetKind, String level, String targetId, String targetTitle,
                                 String targetContentPreview, String parentCommentId,
                                 String parentContentPreview, String parentAuthorName) {}
    private String type;
    private String title;
    private String contentPreview;
    private String authorName;
    private String authorId;
    private String status;
    private String auditStatus;
    private Boolean isPinned;
    private Boolean isFeatured;
    private Long reportCount;
    private Metrics metrics;
    private LocalDateTime publishedAt;
    private LocalDateTime updatedAt;
    private List<String> availableActions;

    @Data
    public static class Metrics {
        private Long views;
        private Long likes;
        private Long comments;
        private Long shares;
    }
}
