package cn.jualn.miniapp.module.report.web.casework;

import cn.jualn.miniapp.module.media.api.growth.GrowthMedia;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class ReportCaseDetailResponse extends ReportCaseItemResponse {
    private List<Resolution> resolutions;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private List<GrowthMedia.File> growthMedia;
    private String content;
    private Author author;
    private List<Evidence> evidence;
    private List<ContextItem> context;
    private List<AuditItem> relatedAudit;

    public record Resolution(Long id, Long operatorId, OffsetDateTime resolvedAt, String decision,
                             String contentAction, String outcome, String remark, List<String> reportIds) {}

    public record Author(String nickname, String avatarText, String statusLabel, LocalDateTime joinedAt,
                         Long publishedCount, Long rejectedCount) {}

    public record Evidence(String reportId, String reporterName, String reporterId, String reason,
                           String remark, LocalDateTime createdAt) {}

    public record ContextItem(String label, String value) {}

    public record AuditItem(String title, String detail, LocalDateTime createdAt, String tone) {}
}
