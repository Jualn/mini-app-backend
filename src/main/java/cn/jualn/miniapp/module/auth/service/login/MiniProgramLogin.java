package cn.jualn.miniapp.module.auth.service.login;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.auth.service.session.OrdinarySessions;
import cn.jualn.miniapp.module.user.api.LoginAccount;
import cn.jualn.miniapp.module.user.service.identity.LoginAccounts;
import cn.jualn.miniapp.third.wx.client.WxClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** Exchanges the mini-program code; User owns registration and identity resolution. */
@Service
@RequiredArgsConstructor
@Slf4j
public class MiniProgramLogin {

    private final WxClient wxClient;
    private final LoginAccounts userIdentities;
    private final OrdinarySessions sessions;

    @Value("${app.mobile-web.binding-enabled:false}")
    private boolean requireBinding;

    /** Requiring a binding disables implicit registration, not the account checks at issuance. */
    public LoginResult login(String code) {
        long start = System.currentTimeMillis();
        log.debug("[AuthService.login][开始] codeLength={}", code.length());

        // WxClient 内部负责与微信服务交互以及失败场景处理，这里只关心 openid。
        String openid = wxClient.getMiniSession(code).getOpenid();
        log.debug("[AuthService.login] openid={}", maskOpenid(openid));

        LoginAccount userInfo = requireBinding ? userIdentities.findByMiniOpenid(openid) : userIdentities.getUserInfo(openid);
        if (userInfo == null)
            throw ContractProblemException.conflict("wechat-binding-required",
                    "Link your existing account before continuing");
        Long userId = userInfo.id();
        if (userId == null) throw ContractProblemException.serviceUnavailable("登录后用户ID为空");
        String token = sessions.startSession(userId, null);
        log.info("result=success operation=login userId={} costMs={}", userInfo.id(), System.currentTimeMillis() - start);
        return new LoginResult(token, userInfo);
    }

    private String maskOpenid(String openid) {
        if (openid == null || openid.length() <= 6) {
            return "***";
        }
        return openid.substring(0, 3) + "***" + openid.substring(openid.length() - 3);
    }
}
