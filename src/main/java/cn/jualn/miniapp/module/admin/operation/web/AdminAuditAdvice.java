package cn.jualn.miniapp.module.admin.operation.web;

import cn.jualn.miniapp.common.web.HttpResponses;
import cn.jualn.miniapp.common.exception.*;
import cn.jualn.miniapp.module.admin.operation.service.history.AdminAuditQueries;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
@RestControllerAdvice(assignableTypes=AdminAuditController.class)
@org.springframework.core.annotation.Order(org.springframework.core.Ordered.HIGHEST_PRECEDENCE)
public class AdminAuditAdvice {
    @ExceptionHandler(ContractProblemException.class) public ResponseEntity<ProblemDetail> problem(ContractProblemException failure) {
        var response=ProblemResponses.contract(failure);
        return HttpResponses.noStore(response);
    }
    @ExceptionHandler({org.springframework.dao.DataAccessException.class,org.springframework.transaction.TransactionException.class})
    public ResponseEntity<ProblemDetail> unavailable(Exception failure) {return problem(AdminAuditQueries.unavailable());}
    @ExceptionHandler({org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class,org.springframework.web.bind.MissingServletRequestParameterException.class})
    public ResponseEntity<ProblemDetail> invalid(Exception failure) {return problem(AdminAuditQueries.invalid());}
}
