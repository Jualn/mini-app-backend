package cn.jualn.miniapp.common.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Set;

/**
 * A stable RFC 9457 failure defined by the accepted cross-client contract.
 */
@Getter
public final class ContractProblemException extends RuntimeException {
    private final HttpStatus status;
    private final String type;
    private final List<Violation> errors;
    private final String diagnostic;
    private String code;
    private String dependency;
    private String providerCode;
    private String safetyCheckReason;
    private String restriction;

    public static ContractProblemException restrictedAdminAuthentication() {
        var problem = ContractProblemException.unauthorized("Management session required");
        problem.code = "ADMIN_ACCOUNT_RESTRICTED";
        return problem;
    }

    public static ContractProblemException articleSafetyUnavailable(String safetyCheckReason, String detail) {
        var problem = new ContractProblemException(HttpStatus.SERVICE_UNAVAILABLE,
                "/problems/content-safety-check-unavailable", detail);
        problem.safetyCheckReason = java.util.Objects.requireNonNull(safetyCheckReason);
        return problem;
    }

    public static ContractProblemException accountContentRestricted(String restriction) {
        if (!Set.of("MUTED", "BANNED").contains(restriction))
            throw new IllegalArgumentException("Invalid restriction");
        var problem = new ContractProblemException(HttpStatus.FORBIDDEN,
                "/problems/account-content-restricted", "Account cannot submit community content");
        problem.restriction = restriction;
        return problem;
    }

    public ContractProblemException(HttpStatus status, String type, String detail) {
        this(status, type, detail, List.of(), null);
    }

    public ContractProblemException(HttpStatus status, String type, String detail, List<Violation> errors) {
        this(status, type, detail, errors, null);
    }

    private ContractProblemException(HttpStatus status, String type, String detail, List<Violation> errors,
                                     String diagnostic) {
        super(detail);
        this.status = status;
        this.type = type;
        this.errors = List.copyOf(errors);
        this.diagnostic = diagnostic;
    }

    public static ContractProblemException growthSourceUnavailable(Enum<?> reason, org.springframework.dao.DataAccessException cause) {
        String detail = cause == null
                ? "We could not verify the information required for growth records. Contact your administrator and provide the traceId."
                : "Growth records are temporarily unavailable. Try again later. If the problem persists, contact your administrator and provide the traceId.";
        var problem = new ContractProblemException(HttpStatus.SERVICE_UNAVAILABLE,
                "/problems/growth-source-unavailable", detail, List.of(), reason.name());
        if (cause != null) problem.initCause(cause);
        return problem;
    }

    public static ContractProblemException preconditionRequired() {
        return new ContractProblemException(HttpStatus.PRECONDITION_REQUIRED,
                "/problems/revision-required", "If-Match is required");
    }

    public static ContractProblemException preconditionFailed() {
        return preconditionFailed(null);
    }

    public static ContractProblemException preconditionFailed(String diagnostic) {
        return new ContractProblemException(HttpStatus.PRECONDITION_FAILED,
                "/problems/revision-mismatch", "The resource has changed; read it again before retrying",
                List.of(), diagnostic);
    }

    public static ContractProblemException conflict(String type, String detail) {
        return new ContractProblemException(HttpStatus.CONFLICT, "/problems/" + type, detail);
    }

    public static ContractProblemException conflict(String type, String detail, List<Violation> errors) {
        return new ContractProblemException(HttpStatus.CONFLICT, "/problems/" + type, detail, errors);
    }

    public static ContractProblemException validation(Violation error) {
        return new ContractProblemException(HttpStatus.BAD_REQUEST, "/problems/validation-error",
                "Request validation failed", List.of(error));
    }

    public static ContractProblemException notificationPreferencesUnavailable() {
        return new ContractProblemException(HttpStatus.SERVICE_UNAVAILABLE,
                "/problems/notification-preferences-unavailable", "通知偏好暂不可用，请稍后重新读取");
    }

    public static ContractProblemException forbidden(String detail) {
        return new ContractProblemException(HttpStatus.FORBIDDEN,
                "/problems/forbidden", "Access forbidden", List.of(), detail);
    }

    public static ContractProblemException notFound(String detail) {
        return new ContractProblemException(HttpStatus.NOT_FOUND,
                "/problems/not-found", "Resource not found", List.of(), detail);
    }

    public static ContractProblemException badRequest(String detail) {
        return new ContractProblemException(HttpStatus.BAD_REQUEST,
                "/problems/validation-error", "Request validation failed",
                List.of(new Violation("request", "", "INVALID_VALUE", "请求参数无效")), detail);
    }

    public static ContractProblemException gone(String detail) {
        return new ContractProblemException(HttpStatus.GONE,
                "/problems/resource-gone", "Resource no longer available", List.of(), detail);
    }

    public static ContractProblemException unprocessable(String detail) {
        return new ContractProblemException(HttpStatus.UNPROCESSABLE_ENTITY,
                "/problems/unprocessable-content", "Unprocessable content", List.of(), detail);
    }

    public static ContractProblemException externalServiceUnavailable(String detail) {
        return new ContractProblemException(HttpStatus.BAD_GATEWAY,
                "/problems/external-service-error", "External service unavailable", List.of(), detail);
    }

    public static ContractProblemException externalServiceUnavailable(String detail, String providerCode) {
        var problem = externalServiceUnavailable(detail);
        problem.providerCode = providerCode;
        return problem;
    }

    public static ContractProblemException serviceUnavailable(String detail) {
        return new ContractProblemException(HttpStatus.SERVICE_UNAVAILABLE,
                "/problems/service-unavailable", "Service unavailable", List.of(), detail);
    }

    public static ContractProblemException serviceUnavailable(String detail, Throwable cause) {
        var problem = new ContractProblemException(HttpStatus.SERVICE_UNAVAILABLE,
                "/problems/service-unavailable", "Service unavailable", List.of(), detail);
        if (cause != null) problem.initCause(cause);
        return problem;
    }

    public static ContractProblemException tooManyRequests(String detail) {
        return new ContractProblemException(HttpStatus.TOO_MANY_REQUESTS,
                "/problems/rate-limited", "Too many requests", List.of(), detail);
    }

    public static ContractProblemException unauthorized(String detail) {
        return new ContractProblemException(HttpStatus.UNAUTHORIZED,
                "/problems/unauthorized", "Authentication required", List.of(), detail);
    }

    public static ContractProblemException dependencyUnavailable(String type, String dependency, String detail) {
        var problem = new ContractProblemException(HttpStatus.SERVICE_UNAVAILABLE, type, detail);
        problem.dependency = dependency;
        return problem;
    }

    public static ContractProblemException dependencyUnavailable(String type, String dependency, String detail, Throwable cause) {
        var problem = dependencyUnavailable(type, dependency, detail);
        if (cause != null) problem.initCause(cause);
        return problem;
    }

    public static ContractProblemException dependencyUnavailable(String type, String dependency, String detail, String providerCode) {
        var problem = dependencyUnavailable(type, dependency, detail);
        problem.providerCode = providerCode;
        return problem;
    }

    public record Violation(String in, String pointer, String code, String detail) {
    }
}
