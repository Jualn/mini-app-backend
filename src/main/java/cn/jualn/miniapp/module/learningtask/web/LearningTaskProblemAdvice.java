package cn.jualn.miniapp.module.learningtask.web;

import cn.dev33.satoken.exception.NotLoginException;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.exception.ProblemResponses;
import cn.jualn.miniapp.module.person.api.PersonResolutionReason;
import cn.jualn.miniapp.common.web.HttpResponses;
import cn.jualn.miniapp.module.learningtask.entity.LearningTask;
import cn.jualn.miniapp.module.learningtask.web.assignment.LearningAssignmentController;
import cn.jualn.miniapp.module.learningtask.web.assignment.LearningTaskWindowController;
import cn.jualn.miniapp.module.learningtask.web.audience.LearningTaskOptionsController;
import cn.jualn.miniapp.module.learningtask.web.audience.LearningTaskSelectedRecipientsController;
import cn.jualn.miniapp.module.learningtask.web.credit.LearningTaskCreditController;
import cn.jualn.miniapp.module.learningtask.web.credit.LearningTaskPointsOptionsController;
import cn.jualn.miniapp.module.learningtask.web.draft.LearningTaskArticleOptionsController;
import cn.jualn.miniapp.module.learningtask.web.draft.LearningTaskConfigurationController;
import cn.jualn.miniapp.module.learningtask.web.draft.LearningTaskDraftController;
import cn.jualn.miniapp.module.learningtask.web.publication.LearningTaskPublicationController;
import cn.jualn.miniapp.module.learningtask.web.submission.LearningTaskFileController;
import cn.jualn.miniapp.module.learningtask.web.submission.LearningTaskSubmissionController;
import org.springframework.core.annotation.Order;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Canonical dependency extension is local to LearningTask, not a new global error convention.
 */
@Order(-1)
@RestControllerAdvice(assignableTypes = {LearningTaskFileController.class, LearningTaskDraftController.class, LearningAssignmentController.class, LearningTaskPublicationController.class, LearningTaskSubmissionController.class, LearningTaskArticleOptionsController.class, LearningTaskOptionsController.class, LearningTaskSelectedRecipientsController.class, LearningTaskConfigurationController.class, LearningTaskPointsOptionsController.class, LearningTaskWindowController.class, LearningTaskCreditController.class})
public class LearningTaskProblemAdvice {
    @ExceptionHandler(NotLoginException.class)
    public ResponseEntity<ProblemDetail> unauthenticated(NotLoginException exception) {
        var response = ProblemResponses.unauthorized();
        return HttpResponses.noStore(response);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ProblemDetail> unreadable(HttpMessageNotReadableException exception) {
        var response = ProblemResponses.unreadable(exception);
        return HttpResponses.noStore(response);
    }

    @ExceptionHandler(ContractProblemException.class)
    public ResponseEntity<ProblemDetail> problem(ContractProblemException exception) {
        var response = ProblemResponses.contract(exception);
        if ("/problems/learning-task-dependency-unavailable".equals(exception.getType())) {
            response.getBody().setProperty("dependency", exception.getMessage());
            if (exception.getStatus().value() == 503 && "PERSON_RESOLVER".equals(exception.getMessage()))
                PersonResolutionReason.findIn(exception).ifPresent(reason ->
                        response.getBody().setProperty("personResolutionReason", reason.name()));
            response.getBody().setDetail("Required LearningTask capability is unavailable");
        }
        return HttpResponses.noStore(response);
    }
}
