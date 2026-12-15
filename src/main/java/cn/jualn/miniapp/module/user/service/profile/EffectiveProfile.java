package cn.jualn.miniapp.module.user.service.profile;

import lombok.Builder;
import lombok.Value;

/** Current public facts, independent of the legacy account representation. */
@Value
@Builder
public class EffectiveProfile {
    Long userId;
    String nickname;
    String avatarUrl;
    String backgroundUrl;
    String bio;

}
