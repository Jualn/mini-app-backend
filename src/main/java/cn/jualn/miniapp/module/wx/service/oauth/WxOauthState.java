package cn.jualn.miniapp.module.wx.service.oauth;

import cn.jualn.miniapp.common.exception.ContractProblemException;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/** Existing Redis wire format. Only the OAuth workflow owns claims, TTLs and side effects. */
final class WxOauthState {
    static final String SUBSCRIBE = "subscribe";
    private static final String OAUTH_MODE_BIND_PREFIX = "bind:";
    private static final String RESOLVED_BIND_PREFIX = "resolved-bind:";
    private static final String RESOLVED_SUBSCRIBE_PREFIX = "resolved-subscribe:";
    private static final String DONE_PREFIX = "done:";

    private WxOauthState() {}

    static String binding(Long userId) {
        return OAUTH_MODE_BIND_PREFIX + userId;
    }

    static boolean isComplete(String stateValue) {
        return stateValue.startsWith(DONE_PREFIX);
    }

    static String redirect(String stateValue) {
        return stateValue.substring(DONE_PREFIX.length());
    }

    static String completed(String redirect) {
        return DONE_PREFIX + redirect;
    }

    static boolean isResolved(String stateValue) {
        return stateValue.startsWith(RESOLVED_BIND_PREFIX)
                || stateValue.startsWith(RESOLVED_SUBSCRIBE_PREFIX);
    }

    static String resolve(String stateValue, String mpOpenid) {
        String encodedOpenid = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(mpOpenid.getBytes(StandardCharsets.UTF_8));
        if (stateValue.startsWith(OAUTH_MODE_BIND_PREFIX)) {
            String userId = stateValue.substring(OAUTH_MODE_BIND_PREFIX.length());
            try {
                Long.parseLong(userId);
            } catch (NumberFormatException invalidState) {
                throw ContractProblemException.badRequest("微信授权状态异常，请重新打开页面");
            }
            return RESOLVED_BIND_PREFIX + userId + ":" + encodedOpenid;
        }
        if (SUBSCRIBE.equals(stateValue)) {
            return RESOLVED_SUBSCRIBE_PREFIX + encodedOpenid;
        }
        throw ContractProblemException.badRequest("微信授权状态异常，请重新打开页面");
    }

    /** A missing binding target means the existing subscription flow, never a new binding. */
    record Identity(Long bindingUserId, String mpOpenid) {}

    static Identity identity(String resolvedState) {
        if (resolvedState.startsWith(RESOLVED_BIND_PREFIX)) {
            String value = resolvedState.substring(RESOLVED_BIND_PREFIX.length());
            int separator = value.indexOf(':');
            if (separator <= 0) {
                throw ContractProblemException.badRequest("微信授权状态异常，请重新打开页面");
            }
            Long userId = Long.valueOf(value.substring(0, separator));
            return new Identity(userId, decodeOpenid(value.substring(separator + 1)));
        }
        if (resolvedState.startsWith(RESOLVED_SUBSCRIBE_PREFIX)) {
            return new Identity(null, decodeOpenid(resolvedState.substring(RESOLVED_SUBSCRIBE_PREFIX.length())));
        }
        throw ContractProblemException.badRequest("微信授权状态异常，请重新打开页面");
    }

    private static String decodeOpenid(String encoded) {
        try {
            return new String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException invalidState) {
            throw ContractProblemException.badRequest("微信授权状态异常，请重新打开页面");
        }
    }
}
