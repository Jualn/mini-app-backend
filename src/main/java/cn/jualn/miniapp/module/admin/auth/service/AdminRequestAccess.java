package cn.jualn.miniapp.module.admin.auth.service;

import cn.jualn.miniapp.module.authorization.model.RbacModels.Decision;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** Servlet ingress only. Never use this projection for a business decision or a locked check. */
public final class AdminRequestAccess {
    private AdminRequestAccess() {}
    private static final String KEY = AdminRequestAccess.class.getName();
    private record Entry(String uri, String method, long actor, Decision candidate) {}

    public static void authenticated(HttpServletRequest request, long actor) {
        bind(request, actor, null);
    }

    static void admitted(Decision decision) {
        var request = current();
        if (request != null) bind(request, decision.userId(), decision);
    }

    private static void bind(HttpServletRequest request, long actor, Decision candidate) {
        if (request.getDispatcherType() == DispatcherType.REQUEST)
            request.setAttribute(KEY, new Entry(request.getRequestURI(), request.getMethod(), actor, candidate));
    }

    private static HttpServletRequest current() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes
                ? attributes.getRequest() : null;
    }

    private static Entry entry(HttpServletRequest request) {
        if (request == null || request.getDispatcherType() != DispatcherType.REQUEST
                || !(request.getAttribute(KEY) instanceof Entry entry)
                || !entry.uri().equals(request.getRequestURI()) || !entry.method().equals(request.getMethod()))
            return null;
        return entry;
    }

    public static Long actor(HttpServletRequest request) {
        var entry = entry(request);
        return entry == null ? null : entry.actor();
    }

    public static Long actor() { return actor(current()); }

    public static Decision candidate(long actor) {
        var entry = entry(current());
        return entry != null && entry.actor() == actor ? entry.candidate() : null;
    }
}
