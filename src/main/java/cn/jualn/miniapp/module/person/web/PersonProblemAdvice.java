package cn.jualn.miniapp.module.person.web;

import cn.jualn.miniapp.module.person.web.identity.PersonIdentityController;
import cn.jualn.miniapp.module.person.web.membership.PersonMembershipController;
import cn.jualn.miniapp.module.person.web.roster.RosterCompletenessController;
import cn.jualn.miniapp.module.person.web.organization.PersonOrganizationsController;
import cn.jualn.miniapp.module.person.web.profile.PersonDirectoryController;
import cn.jualn.miniapp.module.person.web.access.PersonScopesController;
import cn.jualn.miniapp.module.person.web.profile.ManagedPersonController;
import cn.jualn.miniapp.module.person.web.profile.MyPersonBindingController;
import cn.jualn.miniapp.module.person.web.roster.PartyPersonnelController;

import cn.jualn.miniapp.common.web.HttpResponses;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.exception.ProblemResponses;

import cn.dev33.satoken.exception.NotLoginException;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;

import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@Order(-2)
@RestControllerAdvice(assignableTypes = {
        PersonIdentityController.class,
        PersonMembershipController.class,
        RosterCompletenessController.class,
        PersonOrganizationsController.class,
        PersonDirectoryController.class,
        PersonScopesController.class,
        ManagedPersonController.class,
        MyPersonBindingController.class,
        PartyPersonnelController.class
})
public class PersonProblemAdvice {
    @ExceptionHandler(ContractProblemException.class) public ResponseEntity<ProblemDetail> problem(ContractProblemException e) {
        if (e.getStatus()==HttpStatus.SERVICE_UNAVAILABLE && "/problems/people-source-unavailable".equals(e.getType())) {
            e=cn.jualn.miniapp.module.person.PersonProblems.unavailable();
        }
        return HttpResponses.noStore(ProblemResponses.contract(e));
    }
    @ExceptionHandler(NotLoginException.class) public ResponseEntity<ProblemDetail> login(NotLoginException e) { return HttpResponses.noStore(ProblemResponses.unauthorized()); }
    @ExceptionHandler(HttpMessageNotReadableException.class) public ResponseEntity<ProblemDetail> input(HttpMessageNotReadableException e) { return HttpResponses.noStore(ProblemResponses.unreadable(e)); }
    @ExceptionHandler(DataAccessException.class) public ResponseEntity<ProblemDetail> database(DataAccessException e) { return problem(cn.jualn.miniapp.module.person.PersonProblems.unavailable()); }
}
