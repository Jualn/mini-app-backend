package cn.jualn.miniapp.module.notify.service.creation;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.module.notify.entity.Notification;
import cn.jualn.miniapp.module.notify.model.NotifyType;
import cn.jualn.miniapp.module.notify.payload.NotifyPayload;

/** The receipt identity must be reproducible from the original payload and the retained row. */
public final class NotificationReceiptIdentity {
    private NotificationReceiptIdentity() { }

    static String identity(NotifyPayload payload) {
        return identity(payload.getReceiverId(), payload.getSenderId(), payload.getType(),
                payload.getTargetType(), payload.getTargetId());
    }

    public static String identity(Notification row) {
        return identity(row.getUserId(), row.getSenderId(), NotifyType.fromCode(row.getType()),
                TargetType.fromCode(row.getTargetType()), row.getTargetId());
    }

    private static String identity(Long userId, Long senderId, NotifyType type, TargetType targetType, Long targetId) {
        return digest(userId + ":" + senderId + ":" + type + ":" + targetType + ":" + targetId);
    }

    public static String digest(String value) {
        try { return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8))); }
        catch (java.security.NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
}
