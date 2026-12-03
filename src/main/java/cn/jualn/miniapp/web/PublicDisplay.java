package cn.jualn.miniapp.web;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/** The temporary mobile site's explicitly approved read scope. */
@Component
public final class PublicDisplay {
    private static final String ATTRIBUTE = PublicDisplay.class.getName();
    private static final Pattern ROUTE = Pattern.compile(
            "/v1/(home/summary|article-categories|(articles|activities|official-contents)(/[1-9][0-9]{0,18})?|attachments/[1-9][0-9]{0,18})");
    private final boolean enabled;
    private final Scope scope;

    public record Scope(List<Long> articleIds, List<Long> activityIds, List<Long> officialIds) {}

    public PublicDisplay(@Value("${app.public-display.enabled:false}") boolean enabled,
                         @Value("${app.public-display.article-ids:}") String articleIds,
                         @Value("${app.public-display.activity-ids:}") String activityIds,
                         @Value("${app.public-display.official-ids:}") String officialIds) {
        this.enabled = enabled;
        this.scope = new Scope(ids(articleIds), ids(activityIds), ids(officialIds));
    }

    public boolean allowsAnonymous(HttpServletRequest request, String path) {
        if (!enabled || !"GET".equals(request.getMethod()) || !ROUTE.matcher(path).matches()
                || request.getHeader("Authorization") != null || cn.dev33.satoken.stp.StpUtil.getTokenValue() != null) return false;
        request.setAttribute(ATTRIBUTE, scope);
        return true;
    }

    public static Scope current() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes
                ? (Scope) attributes.getRequest().getAttribute(ATTRIBUTE) : null;
    }

    public static ContractProblemException notFound() {
        return new ContractProblemException(HttpStatus.NOT_FOUND, "/problems/not-found", "Content not found");
    }

    public static String fingerprint(List<Long> approvedIds) {
        try {
            var digest = java.security.MessageDigest.getInstance("SHA-256");
            return java.util.HexFormat.of().formatHex(digest.digest(
                    approvedIds.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static List<Long> ids(String value) {
        if (value.isBlank()) return List.of();
        return Arrays.stream(value.split(",", -1)).map(String::strip).map(Long::valueOf).distinct().sorted()
                .peek(id -> {
                    if (id <= 0) throw new IllegalArgumentException("Display IDs must be positive");
                }).toList();
    }
}
