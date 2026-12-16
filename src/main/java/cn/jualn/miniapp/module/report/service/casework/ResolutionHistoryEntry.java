package cn.jualn.miniapp.module.report.service.casework;

import java.time.LocalDateTime;
import java.util.List;

/** Stored resolution, including the original ordered list of covered report IDs. */
public record ResolutionHistoryEntry(Long id, Long operatorId, LocalDateTime resolvedAt, String decision,
                                     String contentAction, String outcome, String remark, List<String> reportIds) {}
