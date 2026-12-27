package cn.jualn.miniapp.common.exception;

import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;

import java.net.URI;
import java.util.List;
import java.util.Objects;

/**
 * Shared Problem response construction; not a ControllerAdvice or Spring bean.
 *
 * <p>This utility builds {@code ResponseEntity<ProblemDetail>} for exceptions that a
 * {@code @ControllerAdvice} has already received.  It is called by the global handler
 * and by scoped module handlers — the single entry point for Problem creation.</p>
 */
public final class ProblemResponses {

    private ProblemResponses() {
    }

    // ── Contract / business entry points (public for module Advice) ──

    public static ResponseEntity<ProblemDetail> contract(ContractProblemException exception) {
        var body = createProblem(exception.getStatus(), exception.getType(),
                exception.getStatus().getReasonPhrase(), exception.getMessage());
        if (exception.getCode() != null) body.setProperty("code", exception.getCode());
        if (exception.getSafetyCheckReason() != null)
            body.setProperty("safetyCheckReason", exception.getSafetyCheckReason());
        if (exception.getRestriction() != null)
            body.setProperty("restriction", exception.getRestriction());
        if (exception.getDependency() != null
                && !"/problems/external-service-error".equals(exception.getType())) {
            body.setProperty("dependency", exception.getDependency());
        }
        if (!exception.getErrors().isEmpty()) body.setProperty("errors", exception.getErrors());
        var response = ResponseEntity.status(exception.getStatus()).contentType(MediaType.APPLICATION_PROBLEM_JSON);
        if ("/problems/notification-preferences-unavailable".equals(exception.getType())
                || "/problems/growth-source-unavailable".equals(exception.getType())) {
            response.cacheControl(org.springframework.http.CacheControl.noStore());
        }
        return response.body(body);
    }

    public static ResponseEntity<ProblemDetail> validation(List<ContractProblemException.Violation> errors) {
        ProblemDetail body = createProblem(HttpStatus.BAD_REQUEST, "/problems/validation-error",
                "Request validation failed", firstDetail(errors));
        body.setProperty("errors", errors);
        return response(body, HttpStatus.BAD_REQUEST);
    }

    public static ResponseEntity<ProblemDetail> unreadable(HttpMessageNotReadableException exception) {
        Throwable cause = exception.getCause();
        for (int depth = 0; cause != null && depth < 10; depth++, cause = cause.getCause()) {
            if (cause instanceof ContractProblemException problem) return contract(problem);
        }
        return validation(List.of(new ContractProblemException.Violation(
                "body", "", "INVALID_VALUE", "请求体格式错误")));
    }

    public static ResponseEntity<ProblemDetail> forbidden(String detail) {
        return problem(HttpStatus.FORBIDDEN, "/problems/forbidden", "Access forbidden", detail);
    }

    public static ResponseEntity<ProblemDetail> unauthorized() {
        return problem(HttpStatus.UNAUTHORIZED, "/problems/unauthorized",
                "Authentication required", "缺少有效的用户身份凭证");
    }

    public static ResponseEntity<ProblemDetail> internalError() {
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "/problems/internal-error",
                "Internal server error", "服务器内部错误");
    }

    public static ResponseEntity<ProblemDetail> problem(HttpStatus status, String type, String title, String detail) {
        return response(createProblem(status, type, title, detail), status);
    }

    // ── Binding helpers (used by GlobalExceptionHandler) ──

    public static List<ContractProblemException.Violation> bindingErrors(String location, BindException exception) {
        return exception.getBindingResult().getAllErrors().stream()
                .map(error -> toViolation(location, error))
                .toList();
    }

    public static ContractProblemException.Violation toViolation(String location, ObjectError error) {
        String pointer = error instanceof FieldError fieldError
                ? fieldPointer(location, fieldError.getField())
                : "";
        return new ContractProblemException.Violation(
                location, pointer, validationCode(error.getCode()),
                Objects.requireNonNullElse(error.getDefaultMessage(), "参数错误"));
    }

    public static String fieldPointer(String location, String field) {
        if (!"body".equals(location)) return field;
        String path = field.replaceAll("\\[([0-9]+)]", ".$1");
        return "/" + path.replace("~", "~0").replace("/", "~1").replace('.', '/');
    }

    public static String validationCode(String code) {
        if ("NotNull".equals(code) || "NotBlank".equals(code) || "NotEmpty".equals(code)) {
            return "REQUIRED";
        }
        return "INVALID_VALUE";
    }

    public static String firstDetail(List<ContractProblemException.Violation> errors) {
        return errors.isEmpty() ? "请求参数错误" : errors.get(0).detail();
    }

    public static String firstCode(String[] codes) {
        return codes == null || codes.length == 0 ? null : codes[0];
    }

    // ── internals ──

    private static ProblemDetail createProblem(HttpStatus status, String type, String title, String detail) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(status, detail);
        body.setType(URI.create(type));
        body.setTitle(title);
        String traceId = MDC.get("traceId");
        if (traceId != null) body.setProperty("traceId", traceId);
        return body;
    }

    private static ResponseEntity<ProblemDetail> response(ProblemDetail body, HttpStatus status) {
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_PROBLEM_JSON).body(body);
    }
}
