package cn.jualn.miniapp.module.admin.auth.service.qrlogin;

import cn.dev33.satoken.jwt.SaJwtUtil;
import cn.dev33.satoken.jwt.exception.SaJwtException;
import cn.dev33.satoken.stp.parameter.SaLoginParameter;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.module.admin.auth.config.AdminAuthProperties;
import cn.jualn.miniapp.module.admin.auth.model.AdminLoginProfile;
import cn.jualn.miniapp.module.admin.auth.model.AdminLoginResult;
import cn.jualn.miniapp.module.admin.auth.model.AdminQrCandidate;
import cn.jualn.miniapp.module.admin.auth.store.AdminAuthStore;
import cn.jualn.miniapp.module.admin.auth.store.AdminQrLoginStore;
import cn.jualn.miniapp.module.admin.auth.support.AdminAuthCrypto;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.user.service.account.UserAccountService;
import cn.jualn.miniapp.module.user.service.account.UserSessionProfiles.Profile;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Map;

/** The reserved credential, its frozen identity and its absolute deadline travel together through recovery. */
@Service
@RequiredArgsConstructor
public class AdminQrTokens {
    public static final String QR_MARKER = "qrLoginV2SessionId";
    private final UserAccountService userAccounts;
    private final AdminAuthStore adminAuthStore;
    private final AdminAuthProperties properties;
    private final AdminQrLoginStore qrStore;
    private final ObjectMapper objectMapper;
    private final CurrentAuthorization authorization;

    @jakarta.annotation.PostConstruct
    public void validateTokenTtl() {
        if (properties.getTokenTtl() == null || properties.getTokenTtl().compareTo(Duration.ofMinutes(5)) <= 0) {
            throw new IllegalArgumentException("Admin token TTL must cover QR login recovery");
        }
    }

    public AdminQrCandidate prepareQrCandidate(long userId, String sessionId, Profile profile, long now) {
        var current=authorization.current(userId);
        if(!current.canUseAdmin()) throw ContractProblemException.unauthorized("未登录或Token已过期");
        qrStore.requireSameTokenStorage();
        long ttl = properties.getTokenTtl().toMillis();
        if (ttl <= Duration.ofMinutes(5).toMillis()) throw ContractProblemException.serviceUnavailable("Invalid admin token TTL for QR recovery");
        String token = AdminStpUtil.STP_LOGIC.createTokenValue(userId, "default-device", ttl / 1000,
                Map.of(QR_MARKER, sessionId,
                    UserAccountService.SESSION_VERSION,
                    Long.toString(userAccounts.sessionVersion(userId))));
        try {
            return new AdminQrCandidate(token, AdminAuthCrypto.sha256(token),
                    objectMapper.writeValueAsString(AdminLoginProfile.forAccount(userId, profile.nickname())), Math.addExact(now, ttl));
        } catch (JsonProcessingException e) { throw ContractProblemException.serviceUnavailable("Cannot freeze QR login profile"); }
    }

    public void materializeQrCandidate(long userId, AdminQrCandidate candidate, long now) {
        qrStore.requireSameTokenStorage();
        if (now >= candidate.tokenExpiresAt()) throw ContractProblemException.serviceUnavailable("QR candidate deadline elapsed");
        if (!AdminAuthCrypto.sameDigest(AdminAuthCrypto.sha256(candidate.token()), candidate.tokenHash())) {
            throw ContractProblemException.serviceUnavailable("QR candidate integrity failure");
        }
        long remaining = (candidate.tokenExpiresAt() - now) / 1000;
        if (remaining <= 0) throw ContractProblemException.serviceUnavailable("QR candidate deadline elapsed");
        // createLoginSession is login's persistence path without response/cookie delivery of an uncommitted candidate.
        AdminStpUtil.STP_LOGIC.createLoginSession(userId, new SaLoginParameter()
                .setToken(candidate.token()).setTimeout(remaining).setIsConcurrent(true).setIsShare(false)
                .setIsLastingCookie(false).setIsWriteHeader(false));
        if (!String.valueOf(userId).equals(String.valueOf(AdminStpUtil.STP_LOGIC.getLoginIdByToken(candidate.token())))
                || AdminStpUtil.STP_LOGIC.getSessionByLoginId(userId, false) == null) {
            throw ContractProblemException.serviceUnavailable("QR candidate login is not ready");
        }
    }

    public String qrMappingKey(AdminQrCandidate candidate) {
        return AdminStpUtil.STP_LOGIC.splicingKeyTokenValue(candidate.token());
    }

    public boolean validQrResult(long userId, String sessionId, AdminQrCandidate candidate, long now) {
        if (!authorization.current(userId).canUseAdmin() || !"ASSIGNMENT".equals(qrResult(candidate).profile().authorizationModel())) return false;
        if (!AdminAuthCrypto.sameDigest(AdminAuthCrypto.sha256(candidate.token()), candidate.tokenHash()) || now >= candidate.tokenExpiresAt()) return false;
        try { if (!sessionId.equals(qrSessionId(candidate.token()))) return false; }
        catch (ContractProblemException invalid) { if (invalid.getStatus() == HttpStatus.UNAUTHORIZED) return false; throw invalid; }
        userAccounts.requireSessionVersion(userId, SaJwtUtil.getPayloadsNotCheck(candidate.token(), AdminStpUtil.LOGIN_TYPE,
                AdminStpUtil.STP_LOGIC.getConfigOrGlobal().getJwtSecretKey()).get(
                    UserAccountService.SESSION_VERSION));
        return String.valueOf(userId).equals(String.valueOf(AdminStpUtil.STP_LOGIC.getLoginIdByToken(candidate.token())))
                && AdminStpUtil.STP_LOGIC.getTokenTimeout(candidate.token()) > 0
                && !adminAuthStore.isTokenRevoked(candidate.tokenHash())
                && qrStore.activated(sessionId, candidate.tokenHash(), userId);
    }

    public void discardQrCandidate(AdminQrCandidate candidate) {
        if (candidate != null) AdminStpUtil.STP_LOGIC.logoutByTokenValue(candidate.token());
    }

    public AdminLoginResult qrResult(AdminQrCandidate candidate) {
        try { return new AdminLoginResult(candidate.token(), objectMapper.readValue(candidate.profileJson(), AdminLoginProfile.class),
                candidate.tokenExpiresAt()); }
        catch (JsonProcessingException e) { throw ContractProblemException.serviceUnavailable("Cannot read frozen QR login profile"); }
    }

    public static String qrSessionId(String token) {
        Object marker;
        try {
            // Simple JWT has no eff claim. This API still verifies signature/loginType; Redis owns expiry.
            marker = SaJwtUtil.getPayloadsNotCheck(token, AdminStpUtil.LOGIN_TYPE,
                    AdminStpUtil.STP_LOGIC.getConfigOrGlobal().getJwtSecretKey()).get(QR_MARKER);
        } catch (SaJwtException e) { throw ContractProblemException.unauthorized("管理端登录状态已经失效"); }
        if (!(marker instanceof String id) || !id.matches("[A-Za-z0-9_-]{22}")) {
            throw ContractProblemException.unauthorized("管理端登录状态已经失效");
        }
        return (String) marker;
    }
}
