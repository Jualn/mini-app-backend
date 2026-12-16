package cn.jualn.miniapp.module.report.service.casework;

import cn.jualn.miniapp.module.post.service.growth.GrowthRecord;
import cn.jualn.miniapp.module.report.model.ReportReason;
import java.time.LocalDateTime;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;

/** Authorized management projection. The cursor comes from the selected rows, not this result. */
@Getter
@Setter(AccessLevel.PACKAGE)
public class ReportCaseItem {
    private GrowthRecord.Link growthRecord;
    private Long targetId;
    private String targetType;
    private String title;
    private String contentPreview;
    private String authorName;
    private Long authorId;
    private Long reportCount;
    private List<ReasonGroup> reasons;
    private String riskLevel;
    private String status;
    private LocalDateTime firstReportedAt;
    private LocalDateTime lastReportedAt;
    private Long waitingMinutes;
    private String handleRemark;

    public record ReasonGroup(ReportReason reason, Long count) {}
}
