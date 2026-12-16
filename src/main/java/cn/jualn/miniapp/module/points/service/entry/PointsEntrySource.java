package cn.jualn.miniapp.module.points.service.entry;

import com.fasterxml.jackson.annotation.JsonInclude;

/** A source reference carries only the identifiers for its evidence kind. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PointsEntrySource(String kind, String recordId, String sessionId, String claimId,
                                String taskId, String assignmentId, String submissionId) {
    static PointsEntrySource service(String recordId, String sessionId) {
        return new PointsEntrySource("SERVICE_PARTICIPATION", recordId, sessionId, null, null, null, null);
    }

    static PointsEntrySource competition(String recordId, String claimId) {
        return new PointsEntrySource("COMPETITION", recordId, null, claimId, null, null, null);
    }

    static PointsEntrySource learning(String taskId, String assignmentId, String submissionId) {
        return new PointsEntrySource("LEARNING_TASK", null, null, null, taskId, assignmentId, submissionId);
    }
}
