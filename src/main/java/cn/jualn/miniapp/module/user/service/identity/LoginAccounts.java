package cn.jualn.miniapp.module.user.service.identity;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.authorization.service.AuthorizationAuthorityService;
import cn.jualn.miniapp.module.user.api.LoginAccount;
import cn.jualn.miniapp.module.user.entity.UserProfile;
import cn.jualn.miniapp.module.user.event.UserCreatedEvent;
import cn.jualn.miniapp.module.user.mapper.UserProfileMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.UUID;

/** 首次注册、邀请登录和小程序身份替换；不负责令牌签发。 */
@Service
@RequiredArgsConstructor
public class LoginAccounts {
    private final UserProfileMapper userProfileMapper;
    private final ApplicationEventPublisher eventPublisher;
    private final AuthorizationAuthorityService authorities;

    /**
     * 根据微信小程序 openid 获取用户基本信息。
     *
     * @param openid 微信小程序openid
     * @return 用户基本信息，用于拼接给登录返回
     */
    @Transactional(rollbackFor = Exception.class)
    public LoginAccount getUserInfo(String openid) {
        if (!StringUtils.hasText(openid)) {
            throw ContractProblemException.conflict("conflict", "openid 不能为空");
        }

        UserProfile userProfile = userProfileMapper.selectOne(
                new LambdaQueryWrapper<UserProfile>()
                        .select(UserProfile::getId, UserProfile::getNickname,
                                UserProfile::getAvatarUrl)
                        .eq(UserProfile::getOpenid, openid)
        );

        if (userProfile == null) {
            userProfile = create(openid);
        }

        return loginAccount(userProfile);
    }

    @Transactional(rollbackFor = Exception.class)
    public LoginAccount createMobileAccount() {
        return loginAccount(create(null));
    }

    public LoginAccount findByMiniOpenid(String openid) {
        var user = userProfileMapper.selectOne(new LambdaQueryWrapper<UserProfile>().eq(UserProfile::getOpenid, openid));
        return user == null ? null : loginAccount(user);
    }

    public LoginAccount mobileAccount(long userId) {
        var user = userProfileMapper.selectById(userId);
        if (user == null || user.getDeletedAt() != null) throw ContractProblemException.unauthorized("未登录或Token已过期");
        return loginAccount(user);
    }

    @Transactional(rollbackFor = Exception.class)
    public void replaceMiniOpenid(long userId, String openid) {
        try {
            if (userProfileMapper.replaceMiniOpenid(userId, openid) != 1)
                throw ContractProblemException.unauthorized("未登录或Token已过期");
            if (userProfileMapper.invalidateSessions(userId) != 1)
                throw ContractProblemException.unauthorized("未登录或Token已过期");
        } catch (DuplicateKeyException conflict) {
            throw ContractProblemException.conflict("openid-already-linked",
                    "This WeChat identity belongs to another account");
        }
    }

    private static LoginAccount loginAccount(UserProfile profile) {
        return new LoginAccount(profile.getId(), profile.getNickname(), profile.getAvatarUrl());
    }

    private UserProfile create(String openid) {
        var user = UserProfile.builder().openid(openid)
                .nickname("用户" + UUID.randomUUID().toString().substring(0, 6)).build();
        userProfileMapper.insert(user);
        authorities.initializeNewUser(user.getId());
        eventPublisher.publishEvent(new UserCreatedEvent(user.getId()));
        return user;
    }
}
