package cn.jualn.miniapp.module.user.service.management;

import cn.jualn.miniapp.module.user.enums.UserStatus;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class AdminUserListItem {

    private cn.jualn.miniapp.module.user.bo.AccountManagement management;
    private Long id;
    private String nickname;
    private String avatarUrl;
    private UserStatus status;
    private Boolean deactivated;
    private String restrictionReason;
    private LocalDateTime restrictionExpiresAt;
    private String agreementVersion;
    private LocalDateTime lastLoginAt;
    private LocalDateTime createdAt;
    private LocalDateTime deactivatedAt;
}
