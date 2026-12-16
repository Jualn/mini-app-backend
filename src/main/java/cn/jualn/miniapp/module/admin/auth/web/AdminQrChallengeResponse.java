package cn.jualn.miniapp.module.admin.auth.web;

public record AdminQrChallengeResponse(AdminQrSessionResponse session, String pollSecret, String imageUrl) {
    @Override public String toString() { return "AdminQrChallengeResponse[credentials redacted]"; }
}
