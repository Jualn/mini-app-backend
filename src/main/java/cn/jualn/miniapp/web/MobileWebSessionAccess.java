package cn.jualn.miniapp.web;

import cn.dev33.satoken.exception.NotLoginException;
import cn.dev33.satoken.jwt.exception.SaJwtException;
import cn.dev33.satoken.stp.StpUtil;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.auth.service.MobileWebInvitations;
import cn.jualn.miniapp.module.auth.service.impl.AuthServiceImpl;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.regex.Pattern;

@Component
@RequiredArgsConstructor
public class MobileWebSessionAccess {
    private static final Pattern DISPLAY = Pattern.compile(
            "/v1/(home/summary|article-categories|(articles|activities|official-contents)(/[1-9][0-9]{0,18})?|attachments/[1-9][0-9]{0,18})");
    private static final Pattern REGISTRATION = Pattern.compile("/v1/activities/[1-9][0-9]{0,18}/registrations");
    private final MobileWebInvitations invitations;

    public void check(HttpServletRequest request, String path) {
        if (request.getHeader("Authorization") == null || !path.startsWith("/v1/") && !path.startsWith("/timeline/")) return;
        String token = StpUtil.getTokenValue();
        if (token == null) return;
        try {
            if (!AuthServiceImpl.MOBILE_WEB.equals(StpUtil.getStpLogic().getExtra(token, AuthServiceImpl.CHANNEL))) return;
        } catch (NotLoginException | SaJwtException failure) {
            return; // Route-specific authentication still handles other tokens.
        }
        String method = request.getMethod();
        if ("POST".equals(method) && "/v1/auth/logout".equals(path)) return;
        if (!invitations.enabled())
            throw new ContractProblemException(HttpStatus.UNAUTHORIZED, "/problems/unauthorized", "Web session closed");
        StpUtil.checkLogin();
        invitations.requireActiveSession(StpUtil.getLoginIdAsLong());

        if ("GET".equals(method) && (DISPLAY.matcher(path).matches() || "/v1/users/me/person-binding".equals(path)
                || "/v1/users/me/activity-registrations".equals(path))) return;
        if ("POST".equals(method) && REGISTRATION.matcher(path).matches()) return;
        if (("GET".equals(method) || "PUT".equals(method) || "DELETE".equals(method)) && path.endsWith("/me")
                && REGISTRATION.matcher(path.substring(0, path.length() - 3)).matches()) return;
        throw new ContractProblemException(HttpStatus.FORBIDDEN, "/problems/forbidden", "Operation unavailable to this Web session");
    }
}
