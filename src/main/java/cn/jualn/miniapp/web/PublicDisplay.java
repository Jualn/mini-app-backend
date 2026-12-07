package cn.jualn.miniapp.web;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.regex.Pattern;

/** Identifies anonymous requests admitted by the temporary display switch. */
@Component
public final class PublicDisplay {
    private static final String ATTRIBUTE = PublicDisplay.class.getName();
    private static final Pattern ROUTE = Pattern.compile(
            "/v1/(home/summary|article-categories|(articles|activities|official-contents)(/[1-9][0-9]{0,18})?|articles/[1-9][0-9]{0,18}/mobile-presentation|attachments/[1-9][0-9]{0,18}|interaction-targets/ARTICLE/[1-9][0-9]{0,18}/comments)");
    private final boolean enabled;
    public PublicDisplay(@Value("${app.public-display.enabled:false}") boolean enabled) {
        this.enabled = enabled;
    }

    public boolean allowsAnonymous(HttpServletRequest request, String path) {
        if (!enabled || !"GET".equals(request.getMethod()) || !ROUTE.matcher(path).matches()
                || request.getHeader("Authorization") != null || cn.dev33.satoken.stp.StpUtil.getTokenValue() != null) return false;
        request.setAttribute(ATTRIBUTE, true);
        return true;
    }

    public static boolean isAnonymousRead() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes
                && Boolean.TRUE.equals(attributes.getRequest().getAttribute(ATTRIBUTE));
    }

    public static ContractProblemException notFound() {
        return new ContractProblemException(HttpStatus.NOT_FOUND, "/problems/not-found", "Content not found");
    }

}
