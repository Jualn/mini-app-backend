package cn.jualn.miniapp.module.user.service.management;

import cn.jualn.miniapp.module.user.enums.UserStatus;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class AdminUserDetail {

    private cn.jualn.miniapp.module.user.bo.AccountManagement management;
    private Long id;
    private String nickname;
    private String avatarUrl;
    private String bio;
    private Integer gender;
    private String openid;
    private Boolean unionidLinked;
    private UserStatus status;
    private Boolean deactivated;
    private String restrictionReason;
    private LocalDateTime restrictionExpiresAt;
    private String agreementVersion;
    private LocalDateTime agreementAgreedAt;
    private LocalDateTime lastLoginAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime deactivatedAt;
}
