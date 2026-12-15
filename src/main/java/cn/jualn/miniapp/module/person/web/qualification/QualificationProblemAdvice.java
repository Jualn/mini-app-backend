package cn.jualn.miniapp.module.person.web.qualification;

import cn.jualn.miniapp.common.web.HttpResponses;
import cn.jualn.miniapp.module.person.web.identity.PartyIdentityController;
import cn.jualn.miniapp.module.person.web.roster.PartyRosterController;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.exception.ProblemResponses;

import cn.jualn.miniapp.module.person.service.support.PersonnelValues;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;

import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import org.springframework.dao.DataAccessException;

/** SQL/driver messages may contain protected bind values; never expose or log them here. */
@Order(-3) @RestControllerAdvice(assignableTypes = {MentorQualificationController.class, PartyIdentityController.class, PartyRosterController.class})
public class QualificationProblemAdvice {
    @ExceptionHandler(ContractProblemException.class)
    public ResponseEntity<ProblemDetail> problem(ContractProblemException e) {
        var mapped=e.getStatus()==HttpStatus.SERVICE_UNAVAILABLE?PersonnelValues.unavailable()
            :e.getStatus()==HttpStatus.FORBIDDEN?PersonnelValues.problem(HttpStatus.FORBIDDEN,"forbidden"):e;
        return HttpResponses.noStore(ProblemResponses.contract(mapped));
    }
    @ExceptionHandler(org.springframework.dao.DuplicateKeyException.class)
    public ResponseEntity<ProblemDetail> duplicate(org.springframework.dao.DuplicateKeyException e) {return problem(PersonnelValues.conflict());}
    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<ProblemDetail> database(DataAccessException e) {return problem(PersonnelValues.unavailable());}
}
