package cn.jualn.miniapp.module.user.web.management;

import cn.jualn.miniapp.module.user.service.management.AccountManagement;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class AdminUserListResponse {

    private AccountManagement management;
    private String id;
    private String nickname;
    private String avatarUrl;
    private String status;
    private String restrictionReason;
    private LocalDateTime restrictionExpiresAt;
    private String agreementVersion;
    private LocalDateTime lastLoginAt;
    private LocalDateTime createdAt;
    private LocalDateTime deactivatedAt;
}
