package cn.jualn.miniapp.common.exception;

import cn.dev33.satoken.exception.NotLoginException;
import cn.dev33.satoken.exception.NotPermissionException;
import cn.dev33.satoken.exception.NotRoleException;
import jakarta.validation.ConstraintViolationException;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.MethodParameter;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.reactive.function.client.WebClientException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

import static cn.jualn.miniapp.common.exception.ProblemResponses.*;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {
    @ExceptionHandler(RateLimitedException.class)
    public ResponseEntity<ProblemDetail> handleQrRate(RateLimitedException exception) {
        ResponseEntity<ProblemDetail> response = problem(HttpStatus.TOO_MANY_REQUESTS, "/problems/rate-limited",
                "Rate limited", "Please wait before retrying");
        return ResponseEntity.status(response.getStatusCode()).headers(response.getHeaders())
                .header("Retry-After", Long.toString(exception.retryAfter())).body(response.getBody());
    }

    @ExceptionHandler(ContractProblemException.class)
    public ResponseEntity<ProblemDetail> handleContractProblem(ContractProblemException exception) {
        if ("/problems/growth-source-unavailable".equals(exception.getType())) {
            if (exception.getCause() instanceof org.springframework.dao.DataAccessException database) {
                var sql = database.getMostSpecificCause() instanceof SQLException cause ? cause : null;
                String state = sql == null ? null : sql.getSQLState();
                String origin = Arrays.stream(database.getStackTrace())
                        .filter(frame -> frame.getClassName().startsWith("cn.jualn.miniapp.module."))
                        .findFirst().map(StackTraceElement::toString).orElse("unknown");
                log.error("result=failure errorCategory=database errorCode=GROWTH_{} exceptionType={} sqlState={} vendorCode={} origin={}",
                        exception.getDiagnostic(), database.getClass().getSimpleName(),
                        state != null && state.matches("[A-Z0-9]{5}") ? state : "unknown",
                        sql == null ? "unknown" : sql.getErrorCode(), origin, database);
            } else {
                log.warn("result=failure errorCategory=internal errorCode=GROWTH_{}", exception.getDiagnostic());
            }
        } else if ("/problems/external-service-error".equals(exception.getType()) || exception.getProviderCode() != null) {
            String code = exception.getProviderCode();
            String safeCode = code != null && code.matches("[A-Za-z0-9_.-]{1,64}") ? code : "unknown";
            log.error("result=failure errorCategory=remote code={} providerCode={}",
                    exception.getStatus().value(), safeCode);
        }
        return contract(exception);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ProblemDetail> handleValidation(MethodArgumentNotValidException exception) {
        String location = "body".equals(parameterLocation(exception.getParameter())) ? "body" : "query";
        List<ContractProblemException.Violation> errors = bindingErrors(location, exception);
        return validation(errors);
    }

    @ExceptionHandler(BindException.class)
    public ResponseEntity<ProblemDetail> handleBind(BindException exception) {
        List<ContractProblemException.Violation> errors = bindingErrors("query", exception);
        return validation(errors);
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ProblemDetail> handleMethodValidation(HandlerMethodValidationException exception) {
        if (exception.isForReturnValue()) return handleException(exception);
        List<ContractProblemException.Violation> errors = exception.getParameterValidationResults().stream()
                .flatMap(result -> result.getResolvableErrors().stream().map(error -> new ContractProblemException.Violation(
                        parameterLocation(result.getMethodParameter()),
                        Objects.requireNonNullElse(result.getMethodParameter().getParameterName(), "parameter"),
                        validationCode(firstCode(error.getCodes())),
                        Objects.requireNonNullElse(error.getDefaultMessage(), "参数错误"))))
                .toList();
        return validation(errors);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ProblemDetail> handleConstraintViolation(ConstraintViolationException exception) {
        List<ContractProblemException.Violation> errors = exception.getConstraintViolations().stream()
                .map(violation -> new ContractProblemException.Violation(
                        "query",
                        violation.getPropertyPath().toString(),
                        validationCode(violation.getConstraintDescriptor().getAnnotation().annotationType().getSimpleName()),
                        violation.getMessage()))
                .toList();
        return validation(errors);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ProblemDetail> handleTypeMismatch(MethodArgumentTypeMismatchException exception) {
        return validation(List.of(new ContractProblemException.Violation(
                parameterLocation(exception.getParameter()), exception.getName(), "INVALID_VALUE", "参数类型错误")));
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ProblemDetail> handleMissingParam(MissingServletRequestParameterException exception) {
        return validation(List.of(new ContractProblemException.Violation(
                "query", exception.getParameterName(), "REQUIRED", "缺少必要参数")));
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    public ResponseEntity<ProblemDetail> handleMissingHeader(MissingRequestHeaderException exception) {
        return validation(List.of(new ContractProblemException.Violation(
                "header", exception.getHeaderName(), "REQUIRED", "缺少必要请求头")));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ProblemDetail> handleNotReadable(HttpMessageNotReadableException exception) {
        return unreadable(exception);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ProblemDetail> handleMaxUploadSize(
            MaxUploadSizeExceededException exception, HttpServletRequest request) {
        if ("/v1/admin/document-imports".equals(request.getRequestURI())) {
            return problem(HttpStatus.PAYLOAD_TOO_LARGE, "/problems/document-import-too-large",
                    "Payload too large", "导入文件或 multipart 请求大小超限");
        }
        return problem(HttpStatus.PAYLOAD_TOO_LARGE, "/problems/payload-too-large",
                "Payload too large", "文件大小超限");
    }

    @ExceptionHandler(MissingServletRequestPartException.class)
    public ResponseEntity<ProblemDetail> handleMissingPart(MissingServletRequestPartException exception) {
        return validation(List.of(new ContractProblemException.Violation(
                "body", fieldPointer("body", exception.getRequestPartName()), "REQUIRED", "缺少必要字段")));
    }

    @ExceptionHandler(NotLoginException.class)
    public ResponseEntity<ProblemDetail> handleNotLogin(NotLoginException exception) {
        return unauthorized();
    }

    @ExceptionHandler(NotPermissionException.class)
    public ResponseEntity<ProblemDetail> handleNotPermission(NotPermissionException exception) {
        return forbidden("无权限访问");
    }

    @ExceptionHandler(NotRoleException.class)
    public ResponseEntity<ProblemDetail> handleNotRole(NotRoleException exception) {
        return forbidden("角色权限不足");
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ProblemDetail> handleMethodNotSupported(HttpRequestMethodNotSupportedException exception) {
        var response = problem(HttpStatus.METHOD_NOT_ALLOWED, "/problems/method-not-allowed",
                "Method not allowed", "当前资源不支持该请求方法");
        return ResponseEntity.status(response.getStatusCode()).headers(response.getHeaders())
                .headers(headers -> headers.setAllow(exception.getHeaders().getAllow())).body(response.getBody());
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ProblemDetail> handleMediaTypeNotSupported(HttpMediaTypeNotSupportedException exception) {
        return problem(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "/problems/unsupported-media-type",
                "Unsupported media type", "不支持的媒体类型");
    }

    @ExceptionHandler(HttpMediaTypeNotAcceptableException.class)
    public ResponseEntity<ProblemDetail> handleMediaTypeNotAcceptable(
            HttpMediaTypeNotAcceptableException exception) {
        return problem(HttpStatus.NOT_ACCEPTABLE, "about:blank",
                "Not acceptable", "请求的响应媒体类型不可用");
    }

    @ExceptionHandler(WebClientException.class)
    public ResponseEntity<ProblemDetail> handleWebClient(WebClientException exception) {
        log.error("result=failure errorCategory=remote exceptionType={}",
                exception.getClass().getSimpleName());
        return problem(HttpStatus.BAD_GATEWAY, "/problems/external-service-error",
                "External service unavailable", "外部服务暂不可用，请稍后再试");
    }

    @ExceptionHandler({NoResourceFoundException.class, org.springframework.web.servlet.NoHandlerFoundException.class})
    public ResponseEntity<ProblemDetail> handleNoResourceFound(Exception exception) {
        return problem(HttpStatus.NOT_FOUND, "/problems/not-found",
                "Resource not found", "资源不存在");
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ProblemDetail> handleDataIntegrity(DataIntegrityViolationException exception) {
        return problem(HttpStatus.CONFLICT, "/problems/data-conflict",
                "Data conflict", "数据状态冲突");
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleException(Exception exception) {
        log.error("result=failure errorCategory=internal exceptionType={}",
                exception.getClass().getSimpleName(), exception);
        if (cn.jualn.miniapp.web.PublicDisplay.isAnonymousRead()
                && (exception instanceof org.springframework.dao.DataAccessException
                || exception instanceof org.springframework.transaction.TransactionException)) {
            return problem(HttpStatus.SERVICE_UNAVAILABLE, "/problems/service-unavailable",
                    "Display temporarily unavailable", "展示内容暂不可用");
        }
        return internalError();
    }

    private String parameterLocation(MethodParameter parameter) {
        if (parameter.hasParameterAnnotation(PathVariable.class)) {
            return "path";
        }
        if (parameter.hasParameterAnnotation(RequestHeader.class)) {
            return "header";
        }
        if (parameter.hasParameterAnnotation(RequestParam.class)) {
            return "query";
        }
        if (parameter.hasParameterAnnotation(RequestBody.class) || parameter.hasParameterAnnotation(RequestPart.class)) {
            return "body";
        }
        return "request";
    }

}
