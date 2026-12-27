package cn.jualn.miniapp.module.points.web.hours;

import cn.jualn.miniapp.module.points.web.appeal.PointsAppealController;
import cn.jualn.miniapp.module.points.web.assessment.PointsAssessmentController;
import cn.jualn.miniapp.module.points.web.competition.CompetitionController;
import cn.jualn.miniapp.module.points.web.imports.ServiceImportController;
import cn.jualn.miniapp.module.points.web.plan.PointsPlanController;
import cn.jualn.miniapp.module.points.web.query.PointsQueryController;
import cn.jualn.miniapp.module.points.web.report.PointsReportController;
import cn.jualn.miniapp.module.points.web.participation.ParticipationOptionsController;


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
@RestControllerAdvice(assignableTypes = {DutyPlanController.class, DutyPlanReadController.class, ServiceHoursController.class, ServiceImportController.class,
        PointsReportController.class, ParticipationOptionsController.class, ServiceItemCreditController.class, PointsAssessmentController.class, PointsAppealController.class, ServiceProposalController.class, PointsPlanController.class, PointsQueryController.class, CompetitionController.class})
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
