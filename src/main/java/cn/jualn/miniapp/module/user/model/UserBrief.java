package cn.jualn.miniapp.module.user.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 供公开展示的用户简档。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserBrief {
    /** 用户 ID。 */
    private Long id;

    /** 昵称。 */
    private String nickname;

    /** 头像 URL。 */
    private String avatarUrl;

    /** Public display fact for future author contracts; never an authorization grant. */
}
