package cn.jualn.miniapp.module.activity.web.registration;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.OffsetDateTime;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record PersonalRegistrationVO(
        String registrationId, String activityId, String status, String formVersion,
        List<Answer> answers, OffsetDateTime submittedAt, OffsetDateTime updatedAt,
        OffsetDateTime cancelledAt, boolean canModify, boolean canCancel, String cancellationOrigin, String cancellationReason, String sessionId,
        java.util.List<String> availableSessionIds, Integer maxSessions, java.util.List<String> assignedSessionIds) {
    public record Answer(String fieldKey, JsonNode value) {
    }
}
