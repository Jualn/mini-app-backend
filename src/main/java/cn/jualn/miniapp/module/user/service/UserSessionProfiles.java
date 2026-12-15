package cn.jualn.miniapp.module.user.service;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.user.enums.UserStatus;
import cn.jualn.miniapp.module.user.mapper.UserProfileMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Fresh account facts for admin sessions. Authorization and QR activation are separate checks. */
@Service
@RequiredArgsConstructor
public class UserSessionProfiles {
    private final UserProfileMapper profiles;
    private final UserAccountService accounts;

    public record Profile(String nickname, UserStatus status) {}

    public Profile getUserProfile(Long userId) {
        if (userId == null) throw ContractProblemException.badRequest("用户ID不能为空");
        var profile = profiles.selectById(userId);
        if (profile == null) throw ContractProblemException.notFound("用户不存在");
        return new Profile(profile.getNickname(), accounts.getUserAuthInfo(userId).getStatus());
    }
}
