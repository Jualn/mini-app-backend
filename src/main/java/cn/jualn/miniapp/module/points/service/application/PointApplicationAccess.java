package cn.jualn.miniapp.module.points.service.application;

import cn.jualn.miniapp.module.person.api.AccountBinding;
import cn.jualn.miniapp.module.person.model.PersonScopeGrant;
import cn.jualn.miniapp.module.points.mapper.PointsAuthorizationAudit;
import cn.jualn.miniapp.module.points.model.acceptance.AcceptingOrganizations;
import cn.jualn.miniapp.module.points.model.acceptance.ApplicationAcceptance;
import cn.jualn.miniapp.module.points.model.acceptance.PointsEligibility;
import cn.jualn.miniapp.module.points.model.application.ApplicationAction;
import cn.jualn.miniapp.module.points.model.application.ApplicationManagement;
import cn.jualn.miniapp.module.points.model.application.PointApplicationDetail;
import cn.jualn.miniapp.module.points.model.application.PointsApplicationQuery;
import cn.jualn.miniapp.module.points.model.application.PointsSubject;

import cn.jualn.miniapp.module.points.service.acceptance.PointsAcceptancePolicy;

import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.points.model.PointsProblems.Dependency;
import cn.dev33.satoken.stp.StpUtil;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.authorization.service.catalog.RbacCatalog;
import cn.jualn.miniapp.module.authorization.model.RbacModels;
import cn.jualn.miniapp.module.authorization.service.access.TransactionalAuthorization;
import cn.jualn.miniapp.module.admin.auth.service.AdminTokenService;
import cn.jualn.miniapp.module.person.service.facts.PersonCatalog;
import cn.jualn.miniapp.module.person.service.facts.PersonFactReaders;
import cn.jualn.miniapp.module.person.service.facts.PersonReadContext;
import cn.jualn.miniapp.module.points.service.access.PointsHttpAccess;
import cn.jualn.miniapp.module.points.mapper.PointsMapper;
import cn.jualn.miniapp.module.user.service.account.UserAccountService;

import java.time.LocalDateTime;
import java.util.Set;
import java.util.stream.LongStream;
import cn.jualn.miniapp.module.points.service.material.MaterialEligibility;

import cn.jualn.miniapp.module.user.service.account.UserCurrentLoginAccess;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import static cn.jualn.miniapp.module.points.model.PointsProblems.forbidden;
import static cn.jualn.miniapp.module.points.model.PointsProblems.missing;
import static cn.jualn.miniapp.module.points.model.PointsProblems.unavailable;

/**
 * Authorization and Person facts for the legacy application ledger. The Person gate, the
 * rechecks and the audit evidence must all use the same transaction-bound context.
 * The material owner only receives the admission subset, never a file or notice executor.
 */
@Service
public class PointApplicationAccess implements MaterialEligibility {
    private static final Object RESOURCE = new Object();
    private final PersonFactReaders facts;
    private final PersonCatalog policy;
    private final TransactionalAuthorization authorization;
    private final AdminTokenService tokens;
    private final UserAccountService users;
    private final RbacCatalog catalog;
    private final CurrentAuthorization preflight;
    private final PointsAcceptancePolicy acceptance;
    private final PersonBusinessScopes profiles;
    private final UserCurrentLoginAccess loginAccess;
    private final PointsMapper db;
    private final TransactionTemplate outside;

    public PointsSubject subject(long user) {
        if (profiles == null) throw unavailable(Dependency.PERSON_RESOLVER);
        AccountBinding binding;
        try {
            binding = profiles.currentAccountBinding(user);
        } catch (ContractProblemException failure) {
            if (failure.getStatus() == HttpStatus.FORBIDDEN) throw forbidden("ineligible");
            throw failure;
        }
        if (binding == null) throw forbidden("ineligible");
        var person = profiles.lifecycle(binding.personId());
        if (person == null) throw unavailable(Dependency.PERSON_RESOLVER);
        if (!"ACTIVE".equals(person.status())) throw forbidden("ineligible");
        return new PointsSubject(binding.personId(), binding.bindingId());
    }

    public boolean self(long user, String person) {
        if (profiles == null || person == null) throw unavailable(Dependency.PERSON_RESOLVER);
        return profiles.historicallyBound(person, user);
    }

    public boolean approvalEligiblePerson(String person) {
        return stageEligiblePerson(person, false);
    }

    public void requirePersonManage(long actor, String person, ApplicationAction action) {
        managePerson(actor, person, action, false);
    }

    private void managePerson(long actor, String person, ApplicationAction action, boolean last) {
        acceptance.ledger(actor, person, last ? context().finalEvaluatedAt() : context().evaluatedAt());
        var at = last ? context().finalEvaluatedAt() : context().evaluatedAt();
        if (action == ApplicationAction.REVERSE && authorization.current(actor, at).managementOwner("POINTS", permissions(action).toArray(String[]::new)) == null) {
            var decision = last ? facts.authorizeFinal(actor, person, PersonScopeGrant.Domain.POINTS, PersonScopeGrant.Action.REVERSE, context()) : facts.authorizePerson(actor, person, PersonScopeGrant.Domain.POINTS, PersonScopeGrant.Action.REVERSE, context());
            if (decision.decision() == PersonFactReaders.Decision.INDETERMINATE)
                throw unavailable(Dependency.AUTHORIZATION);
            if (decision.decision() != PersonFactReaders.Decision.ALLOW) throw missing();
        }
    }

    public void finishPerson(ApplicationAction action, long actor, String person) {
        finalCheck(() -> {
            if (authenticate(action) != actor) throw ContractProblemException.forbidden("无权限访问");
            var at = facts.beginFinalCheck(context());
            requireCurrent(actor, action, at);
            managePerson(actor, person, action, true);
        });
    }

    private static void finalCheck(Runnable check) {
        check.run();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void beforeCommit(boolean readOnly) {
                check.run();
            }
        });
    }

    public PointApplicationAccess(CurrentAuthorization current,
                                  RbacCatalog catalog,
                                  UserAccountService users,
                                  AdminTokenService tokens,
                                  PersonFactReaders facts,
                                  PersonCatalog policy,
                                  TransactionalAuthorization authorization,
                                  PlatformTransactionManager transactions,
                                  PointsAcceptancePolicy acceptance,
                                  PointsMapper db,
                                  PersonBusinessScopes profiles,
                                  UserCurrentLoginAccess loginAccess
    ) {
        this.preflight = current;
        this.facts = facts;
        this.policy = policy;
        this.authorization = authorization;
        this.tokens = tokens;
        this.users = users;
        this.catalog = catalog;
        this.acceptance = acceptance;
        this.db = db;
        this.profiles = profiles;
        this.loginAccess = loginAccess;
        outside = new TransactionTemplate(transactions);
        outside.setPropagationBehavior(TransactionDefinition.PROPAGATION_NOT_SUPPORTED);
    }

    public void requireAdmin(long actor, ApplicationAction action) {
        var codes = permissions(action);
        RbacModels.Decision decision;
        try {
            decision = preflight.current(actor);
        } catch (ContractProblemException failure) {
            if (failure.getStatus() != HttpStatus.SERVICE_UNAVAILABLE) throw failure;
            var problem = unavailable(Dependency.AUTHORIZATION);
            problem.initCause(failure);
            throw problem;
        }
        if (decision.userId() != actor || !decision.accountEligible() || decision.source() != RbacModels.Source.ASSIGNMENT
                || !codes.stream().allMatch(code -> decision.allows(code, "POINTS"))) {
            throw ContractProblemException.forbidden("无权限访问");
        }
        if (!catalog.supports("POINTS", codes)) throw unavailable(Dependency.AUTHORIZATION);
    }

    private static Set<String> permissions(ApplicationAction action) {
        return switch (action) {
            case READ -> Set.of("points:read");
            case REVIEW, MATERIAL_READ -> Set.of("points:read", "points:review");
            case REVERSE, CORRECT -> Set.of("points:read", "points:adjust", "points:adjust-approve");
            default -> throw new IllegalArgumentException("Ordinary session has no admin capabilities");
        };
    }

    private static boolean ordinary(ApplicationAction action) {
        return action == ApplicationAction.MY_READ || action == ApplicationAction.CREATE || action == ApplicationAction.ELIGIBILITY || action == ApplicationAction.CLOSE;
    }

    @Override
    public long actor(ApplicationAction action) {
        // Authentication may read User; suspend the not-yet-open transaction to avoid creating its MVCC snapshot before the gate.
        if (TransactionSynchronizationManager.isActualTransactionActive() && !TransactionSynchronizationManager.hasResource(RESOURCE))
            return outside.execute(status -> authenticate(action));
        long actor = authenticate(action);
        if (TransactionSynchronizationManager.hasResource(RESOURCE)) requireCurrent(actor, action);
        return actor;
    }

    private long authenticate(ApplicationAction action) {
        if (!ordinary(action)) {
            long actor = TransactionSynchronizationManager.hasResource(RESOURCE) ? PointsHttpAccess.authenticateLocked(tokens) : PointsHttpAccess.authenticate(tokens);
            if (!TransactionSynchronizationManager.hasResource(RESOURCE)) requireAdmin(actor, action);
            return actor;
        }
        StpUtil.checkLogin();
        long user = StpUtil.getLoginIdAsLong();
        if (TransactionSynchronizationManager.hasResource(RESOURCE)) loginAccess.require(user);
        else users.assertLoginAllowed(user);
        return user;
    }

    @Override
    public void begin(ApplicationAction action, long actor, long... targets) {
        if (TransactionSynchronizationManager.hasResource(RESOURCE)) throw unavailable(Dependency.AUTHORIZATION);
        try {
            var context = facts.open(LongStream.concat(LongStream.of(actor), LongStream.of(targets)).distinct().sorted().toArray());
            TransactionSynchronizationManager.bindResource(RESOURCE, context);
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void suspend() {
                    TransactionSynchronizationManager.unbindResource(RESOURCE);
                }

                @Override
                public void resume() {
                    TransactionSynchronizationManager.bindResource(RESOURCE, context);
                }

                @Override
                public void afterCompletion(int status) {
                    TransactionSynchronizationManager.unbindResourceIfPossible(RESOURCE);
                }
            });
            if (authenticate(action) != actor) throw ContractProblemException.forbidden("无权限访问");
            requireCurrent(actor, action);
        } catch (ContractProblemException failure) {
            throw mapped(failure, Dependency.AUTHORIZATION);
        }
    }

    private PersonReadContext context() {
        var context = (PersonReadContext) TransactionSynchronizationManager.getResource(RESOURCE);
        if (context == null) throw unavailable(Dependency.AUTHORIZATION);
        return context;
    }

    public LocalDateTime evaluatedAt(LocalDateTime fallback) {
        return context().evaluatedAt();
    }

    private void requireCurrent(long actor, ApplicationAction action) {
        requireCurrent(actor, action, null);
    }

    private void requireCurrent(long actor, ApplicationAction action, LocalDateTime at) {
        try {
            if (ordinary(action)) {
                loginAccess.require(actor);
                return;
            }
            var decision = at == null ? authorization.currentNow(actor) : authorization.current(actor, at);
            if (!decision.accountEligible()) throw ContractProblemException.forbidden("无权限访问");
            if (decision.source() != RbacModels.Source.ASSIGNMENT || !permissions(action).stream().allMatch(code -> decision.allows(code, "POINTS")))
                throw ContractProblemException.forbidden("无权限访问");
            if (!catalog.supports("POINTS", permissions(action))) throw unavailable(Dependency.AUTHORIZATION);
        } catch (DataAccessException failure) {
            var problem = unavailable(Dependency.AUTHORIZATION);
            problem.initCause(failure);
            throw problem;
        }
    }

    @Override
    public boolean eligible(long user) {
        return stageEligible(user, false) && acceptance.hasAcceptingOrganization(user, context(), false);
    }

    @Override
    public void finishAdmission(long user) {
        finish(ApplicationAction.CREATE, user, user, true);
        if (!acceptance.hasAcceptingOrganization(user, context(), true)) throw forbidden("ineligible");
    }

    public PointsEligibility eligibility(long user, LocalDateTime at) {
        if (profiles == null) throw unavailable(Dependency.PERSON_RESOLVER);
        AccountBinding binding;
        try {
            binding = profiles.currentAccountBinding(user);
        } catch (ContractProblemException failure) {
            if (failure.getStatus() == HttpStatus.FORBIDDEN) return new PointsEligibility(false, at, "PERSON_UNAVAILABLE");
            throw failure;
        }
        if (binding == null) return new PointsEligibility(false, at, "NO_BINDING");
        var profile = profiles.lifecycle(binding.personId());
        if (profile == null) throw unavailable(Dependency.PERSON_RESOLVER);
        if (!"ACTIVE".equals(profile.status())) return new PointsEligibility(false, at, "PERSON_UNAVAILABLE");
        if (!stageEligible(user, false)) return new PointsEligibility(false, at, "BUSINESS_STAGE_INELIGIBLE");
        boolean allowed = acceptance.hasAcceptingOrganization(user, context(), false);
        return new PointsEligibility(allowed, at, allowed ? null : "NO_ACCEPTING_ORGANIZATION");
    }

    public AcceptingOrganizations acceptingOrganizations(long user) {
        return acceptance.candidates(user, context());
    }

    public ApplicationAcceptance acceptance(long user, String organization) {
        if (!stageEligible(user, false)) throw forbidden("ineligible");
        return acceptance.bind(user, organization, context());
    }

    public ApplicationManagement management(long actor, PointApplicationDetail application) {
        var result = acceptance.management(actor, application, context());
        if (!result.operations().contains("REVIEW")) return result;
        try {
            return stageEligiblePerson(application.personId(), false) ? result
                    : new ApplicationManagement(result.operations(), result.reviewUnavailableReason(), "BUSINESS_INELIGIBLE");
        } catch (ContractProblemException failure) {
            if (failure.getStatus() != HttpStatus.SERVICE_UNAVAILABLE) throw failure;
            return new ApplicationManagement(result.operations(), result.reviewUnavailableReason(), "DEPENDENCY_UNAVAILABLE");
        }
    }

    public String organizationName(String organization) { return profiles.organizationName(organization); }

    public PointsAcceptancePolicy.Plan organizationPlan(long actor, String view) {
        return acceptance.organizationPlan(actor, view, context());
    }

    public void recheckAcceptance(PointApplicationDetail application) {
        acceptance.currentBasis(application, context(), true);
    }

    public PointsAcceptancePolicy.Plan applicationPlan(long actor, String person, String organization, PointsApplicationQuery query) {
        return acceptance.applications(actor, person, organization, query, context());
    }

    public PointsAcceptancePolicy.Plan personPlan(long actor, String person, String organization) {
        return acceptance.people(actor, person, organization, context());
    }

    public PointsAcceptancePolicy.Plan statisticsPlan(long actor, String organization, boolean accepting) {
        return acceptance.statistics(actor, organization, accepting, context());
    }

    public void requireApplication(long actor, PointApplicationDetail application, ApplicationAction action) {
        acceptance.application(actor, application, action, context(), false);
    }

    public void finishApplication(ApplicationAction action, long actor, PointApplicationDetail application, boolean eligibilityRequired) {
        finalCheck(() -> {
            if (authenticate(action) != actor) throw ContractProblemException.forbidden("无权限访问");
            var at = facts.beginFinalCheck(context());
            requireCurrent(actor, action, at);
            if (!ordinary(action)) acceptance.application(actor, application, action, context(), true);
            else if (!subject(actor).personId().equals(application.personId())) throw missing();
            if (eligibilityRequired && !stageEligiblePerson(application.personId(), true))
                throw forbidden("ineligible");
            if (action == ApplicationAction.CREATE || action == ApplicationAction.REVIEW)
                acceptance.currentBasis(application, context(), true);
        });
    }

    private boolean stageEligible(long user, boolean currentTime) {
        loginAccess.require(user);
        return stageEligiblePerson(subject(user).personId(), currentTime);
    }

    private boolean stageEligiblePerson(String person, boolean currentTime) {
        if (!policy.pointsPolicyReady()) throw unavailable(Dependency.BUSINESS_ELIGIBILITY);
        if (profiles == null) throw unavailable(Dependency.PERSON_RESOLVER);
        var profile = profiles.lifecycle(person);
        if (profile == null) throw unavailable(Dependency.PERSON_RESOLVER);
        if (!"ACTIVE".equals(profile.status())) return false;
        var c = context();
        var fact = currentTime ? facts.identityFinal(person, c) : facts.identity(person, c);
        if (fact.outcome() != PersonFactReaders.Outcome.KNOWN) throw unavailable(Dependency.BUSINESS_ELIGIBILITY);
        if ("NONE".equals(fact.presence())) return false;
        var at = currentTime ? c.finalEvaluatedAt() : c.evaluatedAt();
        return "ACTIVE".equals(fact.status()) && policy.pointsEligibleStage(fact.stageId()) && !fact.validFrom().isAfter(at)
                && (fact.validUntil() == null || fact.validUntil().isAfter(at));
    }

    public void audit(ApplicationAction action, long actor, long user, long application, Long ledger, String key) {
        var c = context();
        db.audit(new PointsAuthorizationAudit(actor, user, action.name(), application, ledger, key, c.txContextId(), Long.parseLong(c.authorityVersion()),
                c.evaluatedAt(), c.finalEvaluatedAt(), policy.pointsPolicySource()));
    }

    public void finish(ApplicationAction action, long actor, long user, boolean eligibilityRequired) {
        finalCheck(() -> {
            if (authenticate(action) != actor) throw ContractProblemException.forbidden("无权限访问");
            var at = facts.beginFinalCheck(context());
            requireCurrent(actor, action, at);
            if (!ordinary(action) || actor != user) throw unavailable(Dependency.AUTHORIZATION);
            if (eligibilityRequired && !stageEligible(user, true)) throw forbidden("ineligible");
        });
    }

    private ContractProblemException mapped(ContractProblemException failure, Dependency dependency) {
        if (failure.getStatus() != HttpStatus.SERVICE_UNAVAILABLE) return failure;
        var result = unavailable(dependency);
        result.initCause(failure);
        return result;
    }
}
