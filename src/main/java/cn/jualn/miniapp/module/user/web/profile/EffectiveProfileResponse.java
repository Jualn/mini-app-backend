package cn.jualn.miniapp.module.user.web.profile;

import com.fasterxml.jackson.annotation.JsonInclude;

/** Canonical effective UserProfile representation. */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record EffectiveProfileResponse(String userId, String nickname, String avatarUrl,
                                 String backgroundUrl, String bio) {}
