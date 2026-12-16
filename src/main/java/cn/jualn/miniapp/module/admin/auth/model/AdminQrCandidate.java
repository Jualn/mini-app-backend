package cn.jualn.miniapp.module.admin.auth.model;

public record AdminQrCandidate(String token, String tokenHash, String profileJson, long tokenExpiresAt) {
    @Override public String toString() { return "AdminQrCandidate[credentials redacted]"; }
}
