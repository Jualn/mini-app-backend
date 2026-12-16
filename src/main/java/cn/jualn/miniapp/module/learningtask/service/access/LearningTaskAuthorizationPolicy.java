package cn.jualn.miniapp.module.learningtask.service.access;

import cn.dev33.satoken.stp.StpUtil;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.module.authorization.model.RbacModels.Decision;
import cn.jualn.miniapp.module.authorization.model.RbacModels.Source;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.authorization.service.catalog.RbacCatalog;
import cn.jualn.miniapp.module.learningtask.entity.LearningTask;
import cn.jualn.miniapp.module.user.service.account.UserAccountService;

import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.Dependency;
import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.missing;
import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.unavailable;

/**
 * LearningTask owning policy. GLOBAL is confined to this namespace; creator is not a grant.
 */
@Service
public class LearningTaskAuthorizationPolicy {
    private static final String NAMESPACE = "LEARNING_TASK";
    private final CurrentAuthorization authorization;
    private final RbacCatalog catalog;
    private final UserAccountService users;
    private final LearningTaskScopePolicy scopes;

    public LearningTaskAuthorizationPolicy(CurrentAuthorization authorization, RbacCatalog catalog, UserAccountService users, LearningTaskScopePolicy scopes) {
        this.authorization = authorization;
        this.catalog = catalog;
        this.users = users;
        this.scopes = scopes;
    }

    public long authorize(TaskAction action, Long owner) {
        return authorize(action, null, owner);
    }

    public long authorize(TaskAction action, Long task, Long owner) {
        if (action == TaskAction.MY_READ || action == TaskAction.CONFIRM || action == TaskAction.SUBMIT) {
            StpUtil.checkLogin();
            long actor = StpUtil.getLoginIdAsLong();
            if (TransactionSynchronizationManager.isActualTransactionActive())
                scopes.begin(actor);
            else users.assertLoginAllowed(actor);
            if (owner != null && owner.longValue() != actor) {
                throw missing();
            }
            return actor;
        }
        AdminStpUtil.STP_LOGIC.checkLogin();
        long actor = AdminStpUtil.STP_LOGIC.getLoginIdAsLong();
        requireAdmin(actor, action);
        if (TransactionSynchronizationManager.isActualTransactionActive())
            scopes.task(actor, action, task);
        return actor;
    }

    /**
     * Fresh primary-DB decision on every invocation, including idempotent replay.
     */
    public void requireAdmin(long actor, TaskAction action) {
        Set<String> codes = permissions(action);
        Decision decision;
        try {
            decision = TransactionSynchronizationManager.isActualTransactionActive() ? scopes.decision(actor) : authorization.current(actor);
        } catch (ContractProblemException failure) {
            if (failure.getStatus() != HttpStatus.SERVICE_UNAVAILABLE) {
                throw failure;
            }
            var problem = unavailable(Dependency.AUTHORIZATION);
            problem.initCause(failure);
            throw problem;
        }
        if (decision.userId() != actor || !decision.accountEligible() || decision.source() != Source.ASSIGNMENT) {
            throw ContractProblemException.forbidden("无权限访问");
        }
        if (!catalog.supports(NAMESPACE, codes)) {
            throw unavailable(Dependency.AUTHORIZATION);
        }
        if (!(Set.of(TaskAction.LATE_WINDOW, TaskAction.ASSIGNMENT_READ, TaskAction.REVIEW_READ).contains(action) ? codes.stream().anyMatch(code -> decision.allows(code, NAMESPACE))
                : codes.stream().allMatch(code -> decision.allows(code, NAMESPACE)))) {
            throw ContractProblemException.forbidden("无权限访问");
        }
    }

    public static Set<String> permissions(TaskAction action) {
        return switch (action) {
            case CREATE, EDIT -> Set.of("learning-task:edit");
            case READ, STATISTICS -> Set.of("learning-task:read");
            case ASSIGNMENT_READ -> Set.of("learning-task:read", "learning-task:manage-window",
                    "learning-task:manage-credit", "learning-submission:correct");
            case PREVIEW, ADD -> Set.of("learning-task:assign");
            case PUBLISH -> Set.of("learning-task:publish", "learning-task:assign");
            case DEADLINE, CANCEL, CLOSE -> Set.of("learning-task:lifecycle");
            case REVOKE -> Set.of("learning-task:revoke");
            case REVIEW_QUEUE -> Set.of("learning-submission:read");
            case REVIEW_READ -> Set.of("learning-submission:read", "learning-submission:correct");
            case FIRST_WINDOW -> Set.of("learning-task:manage-window");
            case LATE_WINDOW -> Set.of("learning-submission:review", "learning-submission:correct");
            case REVIEW_CORRECT -> Set.of("learning-submission:correct");
            case CREDIT_MANAGE -> Set.of("learning-task:manage-credit");
            case REVIEW -> Set.of("learning-submission:read", "learning-submission:review");
            case MY_READ, CONFIRM, SUBMIT ->
                    throw new IllegalArgumentException("Ordinary session requires assignment ownership");
        };
    }
}
