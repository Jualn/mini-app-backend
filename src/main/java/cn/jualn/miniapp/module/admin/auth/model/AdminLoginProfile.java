package cn.jualn.miniapp.module.admin.auth.model;

import java.util.List;

/** Frozen profile JSON also decodes historical optional fields. It is not an authorization decision. */
@com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
public record AdminLoginProfile(String id, String displayName, String avatarText, String roleCode,
        String roleLabel, List<String> permissions, String authorizationModel) {
    public AdminLoginProfile { permissions = permissions == null ? null : List.copyOf(permissions); }

    public static AdminLoginProfile forAccount(long userId, String nickname) {
        return new AdminLoginProfile(Long.toString(userId), nickname == null ? "管理用户" : nickname,
                nickname == null || nickname.isEmpty() ? "管" : nickname.substring(0, 1),
                null, null, null, "ASSIGNMENT");
    }
}
