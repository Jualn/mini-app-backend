package cn.jualn.miniapp.module.report.service.casework;

import cn.jualn.miniapp.module.media.api.growth.GrowthMedia;
import java.time.LocalDateTime;
import java.util.List;

/** Management evidence for this case only. Never used for a reporter's personal history. */
public record ReportCaseDetail(
        ReportCaseItem item, String content, List<GrowthMedia.File> growthMedia, Author author,
        List<Evidence> evidence, List<ContextItem> context, List<ResolutionHistoryEntry> resolutions,
        PreviousHandling previousHandling) {

    public record Author(String nickname, String avatarText, String statusLabel, LocalDateTime joinedAt,
                         Long publishedCount, Long rejectedCount) {}

    public record Evidence(Long reportId, String reporterName, Long reporterId, String reason, String remark,
                           LocalDateTime createdAt) {}

    public record ContextItem(String label, String value) {}

    /** Compatible latest handling projection, distinct from the immutable coverage in resolutions. */
    public record PreviousHandling(Long handlerId, LocalDateTime handledAt) {}
}
