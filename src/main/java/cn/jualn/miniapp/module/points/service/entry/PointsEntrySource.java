package cn.jualn.miniapp.module.points.service.entry;

import com.fasterxml.jackson.annotation.JsonInclude;

/** A source reference carries only the identifiers for its evidence kind. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PointsEntrySource(String kind, String recordId, String sessionId, String claimId,
                                String taskId, String assignmentId, String submissionId) {}
