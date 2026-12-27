package cn.jualn.miniapp.module.points.web;

import cn.jualn.miniapp.module.points.web.acceptance.PointAcceptanceSettingsController;
import cn.jualn.miniapp.module.points.web.application.PointsController;
import cn.jualn.miniapp.module.points.web.material.PointsFileController;

import cn.jualn.miniapp.common.web.HttpResponses;

import org.springframework.http.HttpStatus;
import cn.dev33.satoken.exception.NotLoginException;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.exception.ProblemResponses;
import cn.jualn.miniapp.module.person.api.PersonResolutionReason;
import cn.jualn.miniapp.module.points.model.PointsProblems;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;

import org.springframework.core.annotation.Order;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;

import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@Slf4j
@Order(-1)
@RestControllerAdvice(assignableTypes={PointsController.class,PointsFileController.class,PointAcceptanceSettingsController.class})
public class PointsProblemAdvice {
    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<ProblemDetail> sourceUnavailable(DataAccessException cause) {
        var failure=PointsProblems.unavailable(PointsProblems.Dependency.BUSINESS_ELIGIBILITY);
        failure.initCause(cause);
        return problem(failure);
    }
    @ExceptionHandler(ContractProblemException.class)
    public ResponseEntity<ProblemDetail> problem(ContractProblemException failure) {
        var response=ProblemResponses.contract(failure);
        if("/problems/points-dependency-unavailable".equals(failure.getType())) {
            if(failure.getStatus()==org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE) {
                // One diagnostic at the HTTP outcome boundary; never log private facts, SQL or exception messages.
                log.warn("result=failure errorCode=points-dependency-unavailable dependency={} exceptionType={} origin={} causeType={} causeProblemType={} causeOrigin={}",
                        dependency(failure),failure.getClass().getSimpleName(),origin(failure),
                        failure.getCause()==null?"none":failure.getCause().getClass().getSimpleName(),causeProblemType(failure.getCause()),origin(failure.getCause()));
            }
            response.getBody().setProperty("dependency",failure.getMessage());
            if (failure.getStatus().value() == 503 && "PERSON_RESOLVER".equals(failure.getMessage()))
                PersonResolutionReason.findIn(failure).ifPresent(reason ->
                        response.getBody().setProperty("personResolutionReason", reason.name()));
            response.getBody().setDetail("Required Points capability is unavailable");
        }
        return HttpResponses.noStore(response);
    }
    private static String dependency(ContractProblemException failure) {
        try {return PointsProblems.Dependency.valueOf(failure.getMessage()).name();}
        catch(IllegalArgumentException | NullPointerException unknown) {return "UNKNOWN";}
    }
    private static String origin(Throwable failure) {
        if(failure==null) return "none";
        return java.util.Arrays.stream(failure.getStackTrace())
                .filter(frame->frame.getClassName().startsWith("cn.jualn.miniapp.")
                        && !frame.getClassName().endsWith("Problems")
                        && !frame.getClassName().equals(ContractProblemException.class.getName())
                        && !"unavailable".equals(frame.getMethodName()))
                .findFirst().map(StackTraceElement::toString).orElse("unknown");
    }
    private static String causeProblemType(Throwable cause) {
        if(cause==null) return "none";
        if(cause instanceof ContractProblemException problem && problem.getType()!=null
                && problem.getType().matches("/problems/[a-z0-9-]{1,96}")) return problem.getType();
        return "unknown";
    }
    @ExceptionHandler(NotLoginException.class) public ResponseEntity<ProblemDetail> login(NotLoginException failure) { return HttpResponses.noStore(ProblemResponses.unauthorized()); }
    @ExceptionHandler(HttpMessageNotReadableException.class) public ResponseEntity<ProblemDetail> unreadable(HttpMessageNotReadableException failure) { return HttpResponses.noStore(ProblemResponses.unreadable(failure)); }
}
