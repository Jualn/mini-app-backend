package cn.jualn.miniapp.module.admin.auth.model;

public record AdminLoginResult(String token, AdminLoginProfile profile, long tokenExpiresAt) {
    @Override public String toString() { return "AdminLoginResult[credentials redacted]"; }
}
