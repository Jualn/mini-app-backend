package cn.jualn.miniapp.module.points.controller;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.exception.GlobalExceptionHandler;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.MissingRequestHeaderException;

@Order(-1)
@RestControllerAdvice(assignableTypes = {ServiceHoursController.class, ServiceImportController.class,
        PointsReportController.class, ServiceProposalController.class, PointsPlanController.class, PointsQueryController.class, CompetitionController.class})
@RequiredArgsConstructor
class ServiceHoursProblemAdvice {
    private final GlobalExceptionHandler errors;

    @ExceptionHandler(ContractProblemException.class)
    ResponseEntity<ProblemDetail> business(ContractProblemException failure, HttpServletRequest request) {
        if (failure.getStatus() == HttpStatus.SERVICE_UNAVAILABLE && request.getRequestURI().contains("/service-")) {
            return unavailable();
        }
        return errors.handleContractProblem(failure);
    }

    @ExceptionHandler(DataAccessException.class)
    ResponseEntity<ProblemDetail> storage(DataAccessException failure) {
        return unavailable();
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    ResponseEntity<ProblemDetail> missingHeader(MissingRequestHeaderException failure) {
        return errors.handleContractProblem(ContractProblemException.validation(
                new ContractProblemException.Violation("header", "#/" + failure.getHeaderName(), "REQUIRED",
                        "缺少请求头")));
    }

    private ResponseEntity<ProblemDetail> unavailable() {
        return errors.handleContractProblem(new ContractProblemException(HttpStatus.SERVICE_UNAVAILABLE,
                "/problems/service-unavailable", "当前服务记录或授权数据不可用"));
    }
}
