package cn.jualn.miniapp.module.admin.auth.service.qrlogin;

import cn.jualn.miniapp.module.admin.auth.model.AdminQrSession;

public record AdminQrChallenge(AdminQrSession session, String pollSecret) {
    @Override public String toString() { return "AdminQrChallenge[credentials redacted]"; }
}
