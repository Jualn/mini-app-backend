package cn.jualn.miniapp.module.content.web;

import cn.jualn.miniapp.module.content.model.AdminQaProjection;
import cn.jualn.miniapp.module.media.api.growth.GrowthMedia;
import cn.jualn.miniapp.module.post.api.PostManagementRecord;
import cn.jualn.miniapp.module.post.service.growth.GrowthRecord;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalDateTime;
import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class AdminContentDetailResponse extends AdminContentItemResponse {
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private AdminQaProjection.QaContext qaContext;
    private List<PostManagementRecord> managementHistory;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String editableEtag;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private List<GrowthMedia.File> growthMedia;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private GrowthRecord.Lifecycle growthLifecycle;
    private String content;
    private Author author;
    private List<Attachment> attachments;
    private List<ContextItem> context;
    private List<HistoryItem> history;
    private String rejectReason;

    @Data
    public static class Author {
        private String avatarText;
        private String statusLabel;
        private LocalDateTime joinedAt;
        private Long publishedCount;
        private Long violationCount;
    }

    @Data
    public static class Attachment {
        private String id;
        private String type;
        private String name;
        private String url;
    }

    @Data
    public static class ContextItem {
        private String label;
        private String value;
    }

    @Data
    public static class HistoryItem {
        private String title;
        private String detail;
        private String operator;
        private LocalDateTime createdAt;
        private String tone;
    }
}
