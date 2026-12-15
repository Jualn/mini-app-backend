package cn.jualn.miniapp.module.notify.service.delivery;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.notify.entity.Notification;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.Map;

/** Interprets the same frozen evidence at planning and delivery, including pre-schema rows. */
final class FrozenDeliveryContent {
    private FrozenDeliveryContent() { }

    static Map<String, Object> read(ObjectMapper objectMapper, Notification notification) {
        if (notification.getContentSchemaVersion() == null || notification.getContentPayload() == null) {
            Map<String, Object> fallback = new LinkedHashMap<>();
            fallback.put("title", notification.getTitle());
            fallback.put("content", notification.getContent());
            fallback.put("targetId", notification.getTargetId());
            fallback.put("targetType", notification.getTargetType());
            fallback.put("notificationId", notification.getId().toString());
            return fallback;
        }
        try {
            Map<String, Object> content = objectMapper.readValue(notification.getContentPayload(), new TypeReference<>() { });
            content.put("notificationId", notification.getId().toString());
            return content;
        } catch (Exception invalidSnapshot) {
            throw ContractProblemException.badRequest("通知冻结内容无法解析");
        }
    }

}
