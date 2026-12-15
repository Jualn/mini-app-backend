package cn.jualn.miniapp.module.user.web.profile;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 用户资料响应。
 */
@Data
@Builder
public class UserProfileResponse {

    private Long id;

    private String nickname;

    private String avatarUrl;

    private String backgroundUrl;

    private String bio;

    private Integer gender;



    private Integer status;

    private String statusDesc;

    private Boolean banned;

    private Boolean muted;

    private List<String> capabilities;

    private LocalDateTime createdAt;
}
