package cn.jualn.miniapp.common.web;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

/** Request channel established by the authenticated Web session interceptor. */
public final class MobileWebRequest {
    private static final String CHANNEL = MobileWebRequest.class.getName();

    private MobileWebRequest() {}

    public static void mark(HttpServletRequest request) {
        request.setAttribute(CHANNEL, Boolean.TRUE);
    }

    public static boolean active() {
        var attributes = RequestContextHolder.getRequestAttributes();
        return attributes != null && Boolean.TRUE.equals(attributes.getAttribute(CHANNEL, RequestAttributes.SCOPE_REQUEST));
    }
}
