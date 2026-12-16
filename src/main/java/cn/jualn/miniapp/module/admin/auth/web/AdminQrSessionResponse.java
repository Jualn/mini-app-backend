package cn.jualn.miniapp.module.admin.auth.web;

import cn.jualn.miniapp.module.admin.auth.model.AdminQrLoginV2Status;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record AdminQrSessionResponse(String sessionId, AdminQrLoginV2Status status, Instant expiresAt,
        int pollIntervalMs, Instant confirmedAt, Instant consumedAt) {}
