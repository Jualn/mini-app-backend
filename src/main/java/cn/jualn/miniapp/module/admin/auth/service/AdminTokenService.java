package cn.jualn.miniapp.module.admin.auth.service;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.module.admin.auth.model.AdminLoginProfile;
import cn.jualn.miniapp.module.admin.auth.model.AdminLoginResult;
import cn.jualn.miniapp.module.admin.auth.store.AdminAuthStore;
import cn.jualn.miniapp.module.admin.auth.store.AdminQrLoginStore;
import cn.jualn.miniapp.module.admin.auth.support.AdminAuthCrypto;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.user.enums.UserStatus;
import cn.jualn.miniapp.module.user.service.account.UserAccountService;
import cn.jualn.miniapp.module.user.service.account.UserSessionProfiles.Profile;
import cn.jualn.miniapp.module.user.service.account.UserSessionProfiles;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Duration;

import static cn.jualn.miniapp.module.admin.auth.service.qrlogin.AdminQrTokens.qrSessionId;

/** Management sessions only. Current account eligibility and grants are never inferred from a login snapshot. */
@Service
@RequiredArgsConstructor
@Slf4j
public class AdminTokenService {
    private final UserSessionProfiles userService;
    private final UserAccountService userAccounts;
    private final AdminAuthStore adminAuthStore;
    private final AdminQrLoginStore qrStore;
    private final CurrentAuthorization authorization;

    public long requireAdminAccess() {
        long userId=requireAuthenticatedSession();
        var decision=authorization.current(userId);
        if(!decision.canUseAdmin()) {
            throw ContractProblemException.forbidden("无权限访问");
        }
        AdminRequestAccess.admitted(decision);
        return userId;
    }

    /** Identity only. No grant check and no token revocation merely because grants are empty. */
    public long requireAuthenticatedSessionIdentity() {
        AdminStpUtil.STP_LOGIC.checkLogin();
        String token = AdminStpUtil.STP_LOGIC.getTokenValue();
        if (adminAuthStore.isTokenRevoked(AdminAuthCrypto.sha256(token))) {
            throw ContractProblemException.unauthorized("管理端登录状态已经失效");
        }

        long userId = AdminStpUtil.STP_LOGIC.getLoginIdAsLong();
        if (!validQrActivation(token, userId)) {
            throw ContractProblemException.unauthorized("管理端登录状态已经失效");
        }
        try {
            userAccounts.requireSessionVersion(userId, AdminStpUtil.STP_LOGIC.getExtra(
                    UserAccountService.SESSION_VERSION));
        } catch (ContractProblemException failure) {
            if (failure.getStatus() == HttpStatus.UNAUTHORIZED && userAccounts.isAdminSessionRestricted(userId)) {
                throw ContractProblemException.restrictedAdminAuthentication();
            }
            throw failure;
        }
        return userId;
    }

    public long requireAuthenticatedSession() {
        long userId=requireAuthenticatedSessionIdentity();
        requireSessionProfile(userId);
        return userId;
    }

    private Profile requireSessionProfile(long userId) {
        Profile profile;
        try {
            profile = userService.getUserProfile(userId);
        } catch (ContractProblemException e) {
            if (e.getStatus() != HttpStatus.NOT_FOUND) throw e;
            revokeCurrentToken();
            throw ContractProblemException.unauthorized("管理端登录状态已经失效");
        }
        if (profile.status() == UserStatus.BANNED
                || profile.status() == UserStatus.MUTED) {
            revokeCurrentToken();
            throw ContractProblemException.restrictedAdminAuthentication();
        }
        if (profile.status() != UserStatus.NORMAL) {
            throw ContractProblemException.unauthorized("管理端登录状态已经失效");
        }
        return profile;
    }

    public AdminLoginResult resumeBrowserSession(String token) {
        AdminStpUtil.STP_LOGIC.setTokenValueToStorage(token);
        try {
            long userId = requireAuthenticatedSessionIdentity();
            return new AdminLoginResult(token, AdminLoginProfile.forAccount(userId, requireSessionProfile(userId).nickname()), 0);
        } catch (ContractProblemException | org.springframework.dao.DataAccessException unavailable) {
            if (unavailable instanceof ContractProblemException problem && !problem.getStatus().is5xxServerError()) {
                throw problem;
            }
            var failure = new ContractProblemException(
                    HttpStatus.SERVICE_UNAVAILABLE, "/problems/authentication-unavailable",
                    "Admin session could not be checked");
            failure.initCause(unavailable);
            throw failure;
        }
    }

    public void logoutCurrent() {
        try {
            if (AdminStpUtil.STP_LOGIC.isLogin()) {
                long user = AdminStpUtil.STP_LOGIC.getLoginIdAsLong();
                revokeCurrentToken();
                AdminStpUtil.STP_LOGIC.logout();
                log.info("result=success operation=adminLogout userId={}", user);
            }
        } catch (cn.dev33.satoken.exception.NotLoginException ended) {
            // Idempotent cleanup also works after grant loss or account restriction.
        } catch (ContractProblemException invalid) {
            throw invalid;
        } catch (RuntimeException failure) {
            var unavailable = new ContractProblemException(
                    HttpStatus.SERVICE_UNAVAILABLE, "/problems/authentication-unavailable", "Admin session termination cannot be confirmed");
            unavailable.initCause(failure);
            throw unavailable;
        }
    }

    private void revokeCurrentToken() {
        String token = AdminStpUtil.STP_LOGIC.getTokenValue();
        if (!StringUtils.hasText(token)) {
            return;
        }
        String sessionId = qrSessionId(token);
        if (sessionId != null) qrStore.deactivate(sessionId);
        long timeout = AdminStpUtil.STP_LOGIC.getTokenTimeout();
        if (timeout > 0) {
            adminAuthStore.revokeToken(AdminAuthCrypto.sha256(token), Duration.ofSeconds(timeout));
        }
    }

    private boolean validQrActivation(String token, long userId) {
        String sessionId = qrSessionId(token);
        return qrStore.activated(sessionId, AdminAuthCrypto.sha256(token), userId);
    }
}
