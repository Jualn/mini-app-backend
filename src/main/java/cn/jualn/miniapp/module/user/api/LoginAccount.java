package cn.jualn.miniapp.module.user.api;

/** Account display facts for session issuance, never an authorization or eligibility decision. */
public record LoginAccount(Long id, String nickname, String avatarUrl) {}
