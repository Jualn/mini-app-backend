package cn.jualn.miniapp.module.report.web.casework;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;
import java.util.List;

@Data
@EqualsAndHashCode(callSuper = true)
public class ReportCaseDetailResponse extends ReportCaseItemResponse {
    private java.util.List<cn.jualn.miniapp.module.report.service.casework.ResolutionHistoryEntry> resolutions;
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    private java.util.List<cn.jualn.miniapp.module.media.api.growth.GrowthMedia.File> growthMedia;
    private String content;
    private Author author;
    private List<Evidence> evidence;
    private List<ContextItem> context;
    private List<AuditItem> relatedAudit;

    @Data
    public static class Author {
        private String nickname;
        private String avatarText;
        private String statusLabel;
        private LocalDateTime joinedAt;
        private Long publishedCount;
        private Long rejectedCount;
    }

    @Data
    public static class Evidence {
        private String reportId;
        private String reporterName;
        private String reporterId;
        private String reason;
        private String remark;
        private LocalDateTime createdAt;
    }

    @Data
    public static class ContextItem {
        private String label;
        private String value;
    }

    @Data
    public static class AuditItem {
        private String title;
        private String detail;
        private LocalDateTime createdAt;
        private String tone;
    }
}
