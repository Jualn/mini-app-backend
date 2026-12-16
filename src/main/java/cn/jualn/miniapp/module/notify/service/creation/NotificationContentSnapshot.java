package cn.jualn.miniapp.module.notify.service.creation;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.notify.api.NotificationSource;
import cn.jualn.miniapp.module.notify.model.NotificationCategory;
import cn.jualn.miniapp.module.notify.model.NotificationContent;
import cn.jualn.miniapp.module.notify.payload.NotifyPayload;
import cn.jualn.miniapp.module.notify.service.NotificationObservation;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Keep the stored V1 JSON and its replay digest together. Field order and overlay order are significant. */
record NotificationContentSnapshot(String json, String digest) {
    static NotificationContentSnapshot freeze(NotifyPayload payload, NotificationCategory category,
                                              List<NotificationSource> sources, ObjectMapper objectMapper) {
        Map<String, Object> content = new LinkedHashMap<>();
        content.put("title", payload.getTitle());
        content.put("content", payload.getContent());
        content.put("noticeTitle", payload.getType().getDesc());
        String summary = category == NotificationCategory.POINTS ? "积分结果已更新，请进入小程序查看。"
                : category == NotificationCategory.AUDIT_RESULT ? "审核与处理结果已更新，请进入小程序查看。"
                : category == NotificationCategory.LEARNING_TASK ? "学习任务有新进展，请进入小程序查看。" : payload.getContent();
        content.put("noticeSummary", summary);
        content.put("eventTime", payload.getOccurredAt() == null ? NotificationObservation.now() : payload.getOccurredAt());
        if (payload.isMentorAnswer()) content.put("mentorAnswer", true);
        if (payload.getRegistrationDeadlineTime() != null) content.put("registrationDeadlineTime", payload.getRegistrationDeadlineTime());
        if (payload.getRecipientPersonId() != null) {
            content.put("recipientPersonId", payload.getRecipientPersonId());
            content.put("recipientBindingId", payload.getRecipientBindingId());
        }
        if (payload.getBusinessTime() != null) content.put("businessTime", payload.getBusinessTime());
        if (payload.getReminderPlanId() != null) content.put("reminderPlanId", payload.getReminderPlanId());
        content.put("targetId", payload.getTargetId());
        content.put("targetType", payload.getTargetType() == null ? null : payload.getTargetType().name());
        for (var source : sources) content.putAll(source.content(payload));
        if (payload.getContentData() != null) {
            content.putAll(payload.getContentData().toMap());
        }
        addPresentation(content, payload);
        String frozen;
        try {
            frozen = objectMapper.writeValueAsString(content);
        } catch (JsonProcessingException invalidSnapshot) {
            throw ContractProblemException.badRequest("通知冻结内容无法序列化");
        }
        if (frozen.getBytes(StandardCharsets.UTF_8).length > 65536) {
            throw new IllegalArgumentException("Notification snapshot exceeds 64 KiB");
        }
        return new NotificationContentSnapshot(frozen, contentDigest(frozen, payload, objectMapper));
    }

    private static void addPresentation(Map<String, Object> content, NotifyPayload payload) {
        var snapshot = payload.getSnapshot();
        if (snapshot != null) {
            content.put("presentation", snapshot.presentation());
            content.put("actor", snapshot.actor());
            content.put("subject", snapshot.subject());
            content.put("target", snapshot.target());
        } else {
            content.put("presentation", new NotificationContent.Presentation(
                    payload.getTitle() == null || payload.getTitle().isBlank() ? "通知" : payload.getTitle(),
                    payload.getContent(), null, null, null,
                    payload.getType().isTimedReminder() ? payload.getTitle() : null, null));
            if (payload.getTargetId() != null && payload.getTargetType() != null) {
                String id = payload.getTargetId().toString();
                String subjectType = payload.getTargetType() == TargetType.EXAM ? "PUBLIC_EVENT" : payload.getTargetType().name();
                content.put("subject", new NotificationContent.Subject(subjectType, id));
                switch (payload.getTargetType()) {
                    case POST -> content.put("target", NotificationContent.post(id, null));
                    case ACTIVITY -> content.put("target", new NotificationContent.Target("ACTIVITY_DETAIL", null, null, id, null));
                    case EXAM -> content.put("target", new NotificationContent.Target("PUBLIC_EVENT_DETAIL", null, null, null, id));
                    default -> { }
                }
            }
        }
    }

    private static String contentDigest(String frozen, NotifyPayload payload, ObjectMapper objectMapper) {
        try {
            // eventTime may be generated again on retry. Preserve it in JSON but not in the digest.
            ObjectNode body = (ObjectNode) objectMapper.readTree(frozen);
            body.remove("eventTime");
            String channels = payload.getAllowedChannels() == null ? "default"
                    : payload.getAllowedChannels().stream().map(Enum::name).sorted().toList().toString();
            return NotificationReceiptIdentity.digest(body.toString() + ":" + channels);
        } catch (JsonProcessingException invalid) {
            throw new IllegalStateException("Invalid notification snapshot");
        }
    }
}
