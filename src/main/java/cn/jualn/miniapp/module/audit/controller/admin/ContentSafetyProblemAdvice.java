package cn.jualn.miniapp.module.audit.controller.admin;

import cn.jualn.miniapp.common.web.HttpResponses;
import org.springframework.http.HttpStatus;
import cn.jualn.miniapp.common.exception.*;
import cn.jualn.miniapp.module.audit.service.ReviewConflict;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.*;
import org.springframework.core.annotation.Order;
import org.springframework.dao.*;
@RestControllerAdvice(assignableTypes=AdminReviewController.class) @Order(0)
public class ContentSafetyProblemAdvice {
    @ExceptionHandler(ReviewConflict.class)
    public ResponseEntity<ProblemDetail> conflict(ReviewConflict failure) {
        var response=ProblemResponses.contract(ContractProblemException.conflict("conflict",failure.getMessage()));
        response.getBody().setProperty("conflictCode",failure.getConflictCode());return HttpResponses.noStore(response);
    }
    @ExceptionHandler(DuplicateKeyException.class)
    public ResponseEntity<ProblemDetail> duplicate(DuplicateKeyException failure) {return conflict(new ReviewConflict("review-idempotency-conflict"));}
    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<ProblemDetail> unavailable(DataAccessException failure) {
        return HttpResponses.noStore(ProblemResponses.contract(ContractProblemException.serviceUnavailable("Content safety storage unavailable")));
    }
    @ExceptionHandler(ContractProblemException.class)
    public ResponseEntity<ProblemDetail> contract(ContractProblemException failure) {return HttpResponses.noStore(ProblemResponses.contract(failure));}
}
