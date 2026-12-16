package cn.jualn.miniapp.module.admin.auth.web;

import cn.jualn.miniapp.module.admin.auth.model.*;
import cn.jualn.miniapp.module.admin.auth.service.qrlogin.AdminQrChallenge;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Component
public class AdminQrLoginConverter {
    public AdminQrSessionResponse session(AdminQrSession value) {
        boolean confirmed = value.status() == AdminQrLoginV2Status.CONFIRMED
                || value.status() == AdminQrLoginV2Status.CONSUMED;
        return new AdminQrSessionResponse(value.sessionId(), value.status(), Instant.ofEpochMilli(value.expiresAt()),
                Math.toIntExact(value.pollIntervalMs()), confirmed ? instant(value.confirmedAt()) : null,
                value.status() == AdminQrLoginV2Status.CONSUMED ? instant(value.consumedAt()) : null);
    }
    public AdminQrChallengeResponse created(AdminQrChallenge value) {
        return new AdminQrChallengeResponse(session(value.session()), value.pollSecret(),
                "/v1/admin/auth/qr-login-sessions/" + value.session().sessionId() + "/code");
    }
    public AdminQrScanResponse scan(AdminQrSession value) { return new AdminQrScanResponse(session(value), "ADMIN_WEB"); }
    public AdminLoginResponse result(AdminLoginResult value) {
        var identity = value.profile();
        return new AdminLoginResponse(value.token(), new AdminLoginProfileResponse(identity.id(), identity.displayName(),
                identity.avatarText(), identity.roleCode(), identity.roleLabel(), identity.permissions(),identity.authorizationModel()));
    }
    private Instant instant(Long value) { return value == null ? null : Instant.ofEpochMilli(value); }
}
