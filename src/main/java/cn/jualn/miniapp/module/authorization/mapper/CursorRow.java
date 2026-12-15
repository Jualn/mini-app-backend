package cn.jualn.miniapp.module.authorization.mapper;

import java.time.LocalDateTime;

public record CursorRow(String id, long actor, String binding, long itemOffset, LocalDateTime expiresAt) {
}
