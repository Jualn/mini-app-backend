package cn.jualn.miniapp.module.admin.auth.model;

public record AdminQrSession(String sessionId, AdminQrLoginV2Status status, long expiresAt,
        long pollIntervalMs, Long confirmedAt, Long consumedAt) {}
