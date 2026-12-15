package cn.jualn.miniapp.module.points.controller;


import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.exception.ProblemResponses;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.MissingRequestHeaderException;

@Order(-1)
@RestControllerAdvice(assignableTypes = {ServiceHoursController.class, ServiceImportController.class,
        PointsReportController.class, PointsAssessmentController.class, PointsAppealController.class, ServiceProposalController.class, PointsPlanController.class, PointsQueryController.class, CompetitionController.class})
class ServiceHoursProblemAdvice {

    @ExceptionHandler(DataAccessException.class)
    ResponseEntity<ProblemDetail> storage(DataAccessException failure) {
        return unavailable();
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    ResponseEntity<ProblemDetail> missingHeader(MissingRequestHeaderException failure) {
        return ProblemResponses.contract(ContractProblemException.validation(
                new ContractProblemException.Violation("header", failure.getHeaderName(), "REQUIRED",
                        "缺少请求头")));
    }

    private ResponseEntity<ProblemDetail> unavailable() {
        return ProblemResponses.contract(ContractProblemException.serviceUnavailable("当前服务记录或授权数据不可用"));
    }
}
