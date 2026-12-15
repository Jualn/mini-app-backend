package cn.jualn.miniapp.module.user.service.profile;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProfileUpdateCommand {

    private String nickname;

    private String avatarUrl;

    private String avatarObjectKey;

    private String backgroundUrl;

    private String backgroundObjectKey;

    private String bio;

    private Integer gender;
}
