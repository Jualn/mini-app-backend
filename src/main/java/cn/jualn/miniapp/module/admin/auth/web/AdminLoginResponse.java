package cn.jualn.miniapp.module.admin.auth.web;

public record AdminLoginResponse(String token, AdminLoginProfileResponse profile) {
    @Override public String toString() { return "AdminLoginResponse[credentials redacted]"; }
}
