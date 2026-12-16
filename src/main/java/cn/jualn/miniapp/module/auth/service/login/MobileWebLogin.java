package cn.jualn.miniapp.module.auth.service.login;

import cn.jualn.miniapp.module.auth.service.invitation.MobileWebInvitations;
import cn.jualn.miniapp.module.auth.service.session.OrdinarySessions;
import cn.jualn.miniapp.third.wx.client.WxClient;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Provider calls and session issuance stay outside the invitation transaction. */
@Service
@RequiredArgsConstructor
public class MobileWebLogin {
    private final MobileWebInvitations invitations;
    private final LoginAttemptLimiter limiter;
    private final WxClient wechat;
    private final OrdinarySessions sessions;

    public LoginResult enroll(String peer, String invitationCode, String realName, String studentNumber) {
        invitations.requireEnrollmentEnabled();
        limiter.require(peer);
        var account = invitations.enroll(invitationCode, realName, studentNumber);
        String token = sessions.startSession(account.id(), MobileWebInvitations.hash(invitationCode));
        return new LoginResult(token, account);
    }

    public LoginResult bind(String peer, String invitationCode, String code) {
        invitations.requireBindingEnabled();
        limiter.require(peer);
        String openid = wechat.getMiniSession(code).getOpenid();
        var account = invitations.bind(invitationCode, openid);
        return new LoginResult(sessions.startSession(account.id(), null), account);
    }
}
