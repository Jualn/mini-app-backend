package cn.jualn.miniapp.module.auth.service.session;

import cn.dev33.satoken.stp.StpUtil;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.user.service.account.UserAccountService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/** Issues and ends ordinary sessions only. Admin credentials have a separate owner. */
@Service
@RequiredArgsConstructor
@Slf4j
public class OrdinarySessions {
    public static final String CHANNEL = "session_channel";
    public static final String MOBILE_WEB = "mobile_web";
    public static final String MOBILE_INVITATION = "mobile_invitation";

    private final UserAccountService userAccounts;

    /** Capture and recheck the account version on opposite sides of token issuance. */
    public String startSession(long userId, String mobileInvitationHash) {
        userAccounts.assertLoginAllowed(userId);

        long version = userAccounts.sessionVersion(userId);
        var parameters = new cn.dev33.satoken.stp.parameter.SaLoginParameter()
                .setExtra(UserAccountService.SESSION_VERSION, Long.toString(version));
        if (mobileInvitationHash != null) parameters.setTimeout(8 * 60 * 60).setExtra(CHANNEL, MOBILE_WEB)
                .setExtra(MOBILE_INVITATION, mobileInvitationHash);
        StpUtil.login(userId, parameters);
        userAccounts.assertLoginAllowed(userId);
        userAccounts.requireSessionVersion(userId, version);
        return StpUtil.getTokenValue();
    }

    public void logout() {
        // No current-account or business-grant check: even restricted sessions may end themselves.
        // Redis errors propagate; an unknown logout outcome must not be reported as success.
        try {
            if (StpUtil.isLogin()) {
                long user = StpUtil.getLoginIdAsLong();
                StpUtil.logout();
                log.info("result=success operation=logout userId={}", user);
            }
        } catch (cn.dev33.satoken.exception.NotLoginException ended) {
            // An expired or already-ended session is the same idempotent result.
        } catch (cn.dev33.satoken.jwt.exception.SaJwtException invalid) {
            throw ContractProblemException.unauthorized("未登录或Token已过期");
        } catch (RuntimeException failure) {
            var unavailable = new ContractProblemException(
                    org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, "/problems/authentication-unavailable", "Session termination cannot be confirmed");
            unavailable.initCause(failure);
            throw unavailable;
        }
    }
}
