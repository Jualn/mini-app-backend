package cn.jualn.miniapp.module.user.service.profile;

import cn.jualn.miniapp.module.user.enums.UserStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CurrentProfile {

    private Long id;

    private String nickname;

    private String avatarUrl;

    private String backgroundUrl;

    private String bio;

    private Integer gender;


    private UserStatus status;

    private LocalDateTime lastLoginAt;

    private LocalDateTime createdAt;

    /** Display hints only. Write permission is always rechecked by its owner. */
    public List<String> capabilities() {
        if (status == UserStatus.BANNED) return List.of();
        if (status == UserStatus.MUTED) return List.of("profile:edit");
        return List.of("profile:edit", "post:create", "comment:create");
    }
}
