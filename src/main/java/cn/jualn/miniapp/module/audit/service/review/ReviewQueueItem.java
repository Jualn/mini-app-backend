package cn.jualn.miniapp.module.audit.service.review;

import cn.jualn.miniapp.module.audit.model.SafetyReviewProjection;
import java.time.LocalDateTime;
import java.util.List;
import lombok.Data;

@Data
public class ReviewQueueItem {
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    private cn.jualn.miniapp.module.content.model.ManagementTarget managementTarget;
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    private cn.jualn.miniapp.module.post.service.growth.GrowthRecord.Link growthRecord;
    private Long taskId;
    private Long targetId;
    private String targetType;
    private String title;
    private String contentPreview;
    private Author author;
    private String riskLevel;
    private Integer riskScore;
    private String machineConclusion;
    private List<String> matchedLabels;
    private String sourceType;
    private LocalDateTime submittedAt;
    private long waitingMinutes;
    private Long reportCount;
    private Long attachmentCount;
    private String status;
    private SafetyReviewProjection.Round review;

    @Data
    public static class Author {
        private Long id;
        private String nickname;
        private String avatarUrl;
        private String accountStatus;
        private LocalDateTime joinedAt;
    }
}
