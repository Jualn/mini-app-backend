package cn.jualn.miniapp.module.learningtask.service.access;

import cn.jualn.miniapp.module.person.api.PersonBusinessScope;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.pagination.QueryBoundCursor;
import cn.jualn.miniapp.module.authorization.model.RbacModels;
import cn.jualn.miniapp.module.authorization.model.UnifiedModels.Selection;
import cn.jualn.miniapp.module.authorization.model.UnifiedModels.Target;
import cn.jualn.miniapp.module.authorization.service.access.TransactionalAuthorization;
import cn.jualn.miniapp.module.authorization.service.duty.UnifiedDutyReader;
import cn.jualn.miniapp.module.learningtask.entity.LearningTask;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import cn.jualn.miniapp.module.learningtask.mapper.LearningTaskMapper;
import cn.jualn.miniapp.module.learningtask.model.AssignmentSubject;
import cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.Dependency;
import cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems;
import cn.jualn.miniapp.module.learningtask.model.TaskAudience;
import cn.jualn.miniapp.module.learningtask.model.TaskRecipient;
import cn.jualn.miniapp.module.learningtask.service.assignment.LearningTaskResponsibilities;
import cn.jualn.miniapp.module.person.service.access.PersonAuthorityGate;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.user.service.account.UserCurrentLoginAccess;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.conflict;
import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.invalid;
import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.missing;
import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.unavailable;

/**
 * A task target and its audience must be covered by one complete, current source.
 */
@Service
@RequiredArgsConstructor
public class LearningTaskScopePolicy implements cn.jualn.miniapp.module.learningtask.service.audience.TaskAudienceResolution {
    private final PersonBusinessScopes persons;
    private final TransactionalAuthorization authorization;
    private final UnifiedDutyReader duties;
    private final LearningTaskMapper tasks;
    private final UserCurrentLoginAccess accounts;
    private final LearningTaskResponsibilities responsibilities;
    private final Object contextKey = new Object();

    private static final class Context {
        final long actor;
        final List<Check> checks = new ArrayList<>();
        final List<Target> creations = new ArrayList<>();
        final List<Resolution> resolutions = new ArrayList<>();

        Context(long actor) {
            this.actor = actor;
        }
    }

    private record Resolution(long task, TaskAudience audience,
                              List<TaskRecipient> users) {
    }

    private record Check(TaskAction action, Long task) {
    }

    public void begin(long actor) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) throw unavailable(Dependency.AUTHORIZATION);
        var current = (Context) TransactionSynchronizationManager.getResource(contextKey);
        if (current != null) {
            if (current.actor != actor) throw unavailable(Dependency.AUTHORIZATION);
            return;
        }
        if (!Integer.valueOf(java.sql.Connection.TRANSACTION_REPEATABLE_READ).equals(TransactionSynchronizationManager.getCurrentTransactionIsolationLevel()))
            throw unavailable(Dependency.AUTHORIZATION);
        authorization.begin(PersonAuthorityGate.Access.SHARED, actor);
        accounts.require(actor);
        TransactionSynchronizationManager.bindResource(contextKey, new Context(actor));
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                TransactionSynchronizationManager.unbindResourceIfPossible(contextKey);
            }
        });
    }

    public RbacModels.Decision decision(long actor) {
        begin(actor);
        return authorization.currentNow(actor);
    }

    private LocalDateTime now() {
        return authorization.now();
    }

    private List<PersonBusinessScope> sources(long actor, String code, String... permissions) {
        return duties.effectiveOperations(actor, code, now(), permissions);
    }

    private <T> T personFact(java.util.function.Supplier<T> read) {
        try {
            return read.get();
        } catch (ContractProblemException failure) {
            if (failure.getStatus() == HttpStatus.SERVICE_UNAVAILABLE) {
                var problem = unavailable(Dependency.PERSON_RESOLVER);
                problem.initCause(failure);
                throw problem;
            }
            if (failure.getStatus() == HttpStatus.CONFLICT)
                throw conflict("resource-unavailable");
            throw failure;
        }
    }

    private List<Target> audience(Selection s) {
        return s.audienceTargets() == null ? List.of(s.target()) : s.audienceTargets();
    }

    private Selection selection(PersonBusinessScope s) {
        return duties.decode(s.selection(), Selection.class);
    }

    private boolean covers(Target ceiling, Target target) {
        return ceiling != null && target != null && ("PLATFORM".equals(ceiling.type()) || ceiling.equals(target));
    }

    private Target taskTarget(long task) {
        var row = tasks.selectById(task);
        if (row == null) throw missing();
        if (row.getManagementTarget() == null) throw unavailable(Dependency.AUTHORIZATION);
        return storedTarget(row.getManagementTarget());
    }

    private Target storedTarget(String value) {
        var target = duties.decode(value, Target.class);
        if (target == null || target.personId() != null || !("PLATFORM".equals(target.type()) && target.organizationId() == null
                || "ORGANIZATION".equals(target.type()) && target.organizationId() != null))
            throw unavailable(Dependency.AUTHORIZATION);
        return target;
    }

    private boolean review(TaskAction action) {
        return action == TaskAction.REVIEW || action == TaskAction.REVIEW_READ || action == TaskAction.REVIEW_QUEUE;
    }

    public void task(long actor, TaskAction action, Long task) {
        begin(actor);
        if (task != null) requireTask(actor, action, task);
        Object resource = TransactionSynchronizationManager.getResource(contextKey);
        if (resource != null) {
            ((Context) resource).checks.add(new Check(action, task));
        }
    }

    private void requireTask(long actor, TaskAction action, long task) {
        Target target = taskTarget(task);
        if (authorization.currentNow(actor).managementOwner("LEARNING_TASK", LearningTaskAuthorizationPolicy.permissions(action).toArray(String[]::new)) != null)
            return;
        boolean covered = switch (action) {
            case ASSIGNMENT_READ -> coversTask(actor, target, "LEARNING_MANAGE", "learning-task:read")
                    || coversTask(actor, target, "LEARNING_WINDOW_MANAGE", "learning-task:manage-window")
                    || coversTask(actor, target, "LEARNING_CREDIT_MANAGE", "learning-task:manage-credit")
                    || coversTask(actor, target, "LEARNING_REVIEW_CORRECT", "learning-submission:correct");
            case REVIEW_READ -> coversTask(actor, target, "LEARNING_REVIEW", "learning-submission:read")
                    || coversTask(actor, target, "LEARNING_REVIEW_CORRECT", "learning-submission:correct");
            case FIRST_WINDOW -> coversTask(actor, target, "LEARNING_WINDOW_MANAGE", "learning-task:manage-window");
            case LATE_WINDOW -> coversTask(actor, target, "LEARNING_REVIEW", "learning-submission:review")
                    || coversTask(actor, target, "LEARNING_REVIEW_CORRECT", "learning-submission:correct");
            case REVIEW_CORRECT -> coversTask(actor, target, "LEARNING_REVIEW_CORRECT", "learning-submission:correct");
            case CREDIT_MANAGE -> coversTask(actor, target, "LEARNING_CREDIT_MANAGE", "learning-task:manage-credit");
            default -> coversTask(actor, target, review(action) ? "LEARNING_REVIEW" : "LEARNING_MANAGE",
                    LearningTaskAuthorizationPolicy.permissions(action).toArray(String[]::new));
        };
        if (!covered) throw missing();
    }

    private boolean coversTask(long actor, Target target, String duty, String... permissions) {
        return authorization.currentNow(actor).managementOwner("LEARNING_TASK", permissions) != null
                || sources(actor, duty, permissions).stream().anyMatch(s -> covers(selection(s).target(), target));
    }

    public void replacement(long actor, Target current, long previous, boolean publishing) {
        begin(actor);
        var source = taskTarget(previous);
        String[] permissions = publishing ? new String[]{"learning-task:publish", "learning-task:assign"}
                : new String[]{"learning-task:edit"};
        Runnable verify = () -> {
            if (authorization.currentNow(actor).managementOwner("LEARNING_TASK", permissions) != null) return;
            if (sources(actor, "LEARNING_MANAGE", permissions).stream().noneMatch(s ->
                    covers(selection(s).target(), current) && covers(selection(s).target(), source))) throw missing();
        };
        verify.run();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void beforeCommit(boolean readOnly) {
                verify.run();
            }
        });
    }

    public void independentCorrection(long actor, String personId) {
        if (personId != null && persons.historicallyBound(personId, actor))
            throw ContractProblemException.forbidden("Self review is not allowed");
    }

    public void creditUse(long actor, Target target, String organization, boolean manage) {
        begin(actor);
        var planTarget = new Target("ORGANIZATION", null, organization);
        requireCreditUse(actor, target, planTarget, manage);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void beforeCommit(boolean readOnly) {
                requireCreditUse(actor, target, planTarget, manage);
            }
        });
    }

    private void requireCreditUse(long actor, Target target, Target planTarget, boolean manage) {
        String permission = manage ? "learning-task:manage-credit" : "learning-task:publish";
        String duty = manage ? "LEARNING_CREDIT_MANAGE" : "LEARNING_MANAGE";
        if (authorization.currentNow(actor).managementOwner("LEARNING_TASK", permission) != null) return;
        if (sources(actor, duty, permission).stream()
                .noneMatch(source -> covers(selection(source).target(), planTarget)
                        && covers(selection(source).target(), target))) throw missing();
    }

    public void creation(long actor, Target target) {
        begin(actor);
        requireCreation(actor, target);
        Object resource = TransactionSynchronizationManager.getResource(contextKey);
        if (resource != null) {
            ((Context) resource).creations.add(target);
        }
    }

    private void requireCreation(long actor, Target target) {
        if (target == null || target.personId() != null || !("PLATFORM".equals(target.type()) && target.organizationId() == null || "ORGANIZATION".equals(target.type()) && target.organizationId() != null))
            throw invalid("managementTarget");
        if ("ORGANIZATION".equals(target.type())) personFact(() -> {
            persons.requireOrganization(target.organizationId());
            return null;
        });
        if (authorization.currentNow(actor).managementOwner("LEARNING_TASK", "learning-task:edit") != null) return;
        if (sources(actor, "LEARNING_MANAGE", "learning-task:edit").stream().noneMatch(s -> covers(selection(s).target(), target)))
            throw missing();
    }

    public TaskReadScope readable(long actor, boolean review) {
        begin(actor);
        var sources = new ArrayList<>(sources(actor, review ? "LEARNING_REVIEW" : "LEARNING_MANAGE"));
        var decision = authorization.currentNow(actor);
        boolean owner = decision.managementOwner("LEARNING_TASK", review ? "learning-submission:read" : "learning-task:read") != null;
        var ids = tasks.selectList(Wrappers.lambdaQuery(LearningTask.class)
                .select(LearningTask::getId, LearningTask::getManagementTarget)
                .isNotNull(LearningTask::getManagementTarget)).stream().filter(t -> {
            var target = storedTarget(t.getManagementTarget());
            return owner || sources.stream().anyMatch(s -> covers(selection(s).target(), target));
        }).map(LearningTask::getId).toList();
        return new TaskReadScope(ids);
    }

    private boolean personCovered(String person, List<Target> ceilings, LocalDateTime at) {
        return peopleCovered(List.of(person), ceilings, at);
    }

    private boolean peopleCovered(Collection<String> people, List<Target> ceilings, LocalDateTime at) {
        if (people.isEmpty() || ceilings.stream().anyMatch(t -> "PLATFORM".equals(t.type()))) return true;
        var explicit = new HashSet<String>();
        var organizations = new LinkedHashSet<String>();
        for (var target : ceilings) {
            if ("PERSON".equals(target.type())) explicit.add(target.personId());
            if ("ORGANIZATION".equals(target.type())) organizations.add(target.organizationId());
        }
        var remaining = people.stream().filter(person -> !explicit.contains(person)).toList();
        if (remaining.isEmpty()) return true;
        if (organizations.isEmpty()) return false;
        return personFact(() -> persons.allInAnyOrganization(remaining, List.copyOf(organizations), at));
    }

    private boolean accountCovered(long user, List<Target> ceilings, LocalDateTime at) {
        if (ceilings.stream().anyMatch(t -> "PLATFORM".equals(t.type()))) return true;
        String person = responsibilities.accountPerson(user);
        return person != null && personCovered(person, ceilings, at);
    }

    private List<String> expand(List<Target> targets, LocalDateTime at) {
        var result = new TreeSet<String>();
        for (var t : targets)
            switch (t.type()) {
                case "PLATFORM" -> result.addAll(persons.people());
                case "PERSON" -> result.add(t.personId());
                case "ORGANIZATION" -> result.addAll(personFact(() -> persons.rosterMembers(t.organizationId(), at)));
                default -> throw unavailable(Dependency.PERSON_RESOLVER);
            }
        return List.copyOf(result);
    }

    public Target optionTarget(long actor, Long task, String type, String org) {
        begin(actor);
        if (task != null) {
            if (type != null || org != null) throw invalid("managementTarget");
            requireTask(actor, TaskAction.READ, task);
            var row = tasks.selectById(task);
            if (row == null) throw missing();
            if (!"DRAFT".equals(row.getStatus()) && !"PUBLISHED".equals(row.getStatus()))
                throw conflict("state-conflict");
            return taskTarget(task);
        }
        var target = new Target(type, null, org);
        if (!("PLATFORM".equals(target.type()) && target.organizationId() == null || "ORGANIZATION".equals(target.type()) && target.organizationId() != null))
            throw invalid("managementTarget");
        if ("ORGANIZATION".equals(target.type())) personFact(() -> {
            persons.requireOrganization(target.organizationId());
            return null;
        });
        if (optionCeilings(actor, target, true).isEmpty()) throw missing();
        return target;
    }

    public List<Target> selectedRecipientCeilings(long actor, long task) {
        begin(actor);
        requireTask(actor, TaskAction.ASSIGNMENT_READ, task);
        return recipientCeilings(actor, taskTarget(task), "learning-task:read");
    }

    /** Search only the positive disclosure projection under the same operation ceiling and Person gate. */
    public List<Target> assignmentSearchCeilings(long actor, long task) {
        var ceilings = selectedRecipientCeilings(actor, task);
        if (ceilings.stream().noneMatch(t -> "PLATFORM".equals(t.type()))) {
            var organizations = ceilings.stream().filter(t -> "ORGANIZATION".equals(t.type()))
                    .map(Target::organizationId).distinct().toList();
            personFact(() -> { persons.requireMembershipSearchEvidence(organizations); return null; });
        }
        return ceilings;
    }

    public LocalDateTime assignmentSearchAt() { return now(); }

    public List<Target> previewRecipientCeilings(long actor, long task) {
        begin(actor);
        requireTask(actor, TaskAction.PREVIEW, task);
        return optionCeilings(actor, taskTarget(task), draftOptions(task));
    }

    // Options are a search of known candidates, not an expansion of the entire roster.
    public List<Target> optionCeilings(long actor, Target target, boolean draft) {
        var result = new ArrayList<>(recipientCeilings(actor, target, "learning-task:assign"));
        if (draft) result.addAll(recipientCeilings(actor, target, "learning-task:edit"));
        return result.stream().distinct().toList();
    }

    public boolean draftOptions(Long task) {
        return task == null || "DRAFT".equals(tasks.selectById(task).getStatus());
    }

    private List<Target> recipientCeilings(long actor, Target target, String permission) {
        begin(actor);
        if (authorization.currentNow(actor).managementOwner("LEARNING_TASK", permission) != null)
            return List.of(new Target("PLATFORM", null, null));
        return sources(actor, "LEARNING_MANAGE", permission).stream().filter(s -> covers(selection(s).target(), target))
                .flatMap(s -> audience(selection(s)).stream()).distinct().toList();
    }

    public boolean selectedRecipientCovered(
            AssignmentSubject subject, List<Target> ceilings) {
        if (ceilings.stream().anyMatch(t -> "PLATFORM".equals(t.type()))) return true;
        if (ceilings.isEmpty()) return false;
        String person = "PERSON".equals(subject.type()) ? subject.personId()
                : personFact(() -> persons.trustedBoundPerson(Long.parseLong(subject.userId())));
        return person != null && personCovered(person, ceilings, now());
    }

    /** Current read disclosure only; never substitutes for single-source write authorization. */
    public Set<String> coveredRecipients(List<AssignmentSubject> subjects, List<Target> ceilings, boolean preview) {
        if (subjects.isEmpty()) return Set.of();
        if (ceilings.stream().anyMatch(t -> "PLATFORM".equals(t.type())))
            return subjects.stream().map(AssignmentSubject::key).collect(java.util.stream.Collectors.toSet());
        // Account previews and historical selections deliberately have different binding trust behavior.
        // Preserve those exact checks (and their ordering) for mixed/account reads.
        if (subjects.stream().anyMatch(s -> !"PERSON".equals(s.type())))
            return subjects.stream().filter(s -> preview
                    ? optionCovered(s.type(), s.userId() == null ? s.personId() : s.userId(), ceilings)
                    : selectedRecipientCovered(s, ceilings))
                    .map(AssignmentSubject::key).collect(java.util.stream.Collectors.toSet());
        var explicit = ceilings.stream().filter(t -> "PERSON".equals(t.type()))
                .map(Target::personId).collect(java.util.stream.Collectors.toSet());
        var organizations = ceilings.stream().filter(t -> "ORGANIZATION".equals(t.type()))
                .map(Target::organizationId).distinct().toList();
        var remaining = subjects.stream().map(AssignmentSubject::personId)
                .filter(person -> !explicit.contains(person)).toList();
        var matched = personFact(() -> persons.peopleInAnyOrganization(remaining, organizations, now()));
        return subjects.stream().filter(s -> explicit.contains(s.personId()) || matched.contains(s.personId()))
                .map(AssignmentSubject::key).collect(java.util.stream.Collectors.toSet());
    }

    public boolean optionCovered(String type, String id, List<Target> ceilings) {
        return "PERSON".equals(type) ? personCovered(id, ceilings, now()) : accountCovered(Long.parseLong(id), ceilings, now());
    }

    public String configurationOrganizationName(long actor, long task, String organization) {
        if (!configurationOrganizationReadable(actor, task, organization)) return null;
        var fact = persons.organizationFact(organization);
        return fact == null ? null : fact.name();
    }

    /** Task-specific display scope; does not grant directory or plan browsing permissions. */
    public boolean configurationOrganizationReadable(long actor, long task, String organization) {
        if (organization == null) return false;
        begin(actor);
        var target = taskTarget(task);
        return organization.equals(target.organizationId()) ||
                authorization.currentNow(actor).managementOwner("LEARNING_TASK", "learning-task:read") != null ||
                sources(actor, "LEARNING_MANAGE", "learning-task:read").stream()
                        .filter(s -> covers(selection(s).target(), target))
                        .flatMap(s -> audience(selection(s)).stream())
                        .anyMatch(t -> "PLATFORM".equals(t.type()) || organization.equals(t.organizationId()));
    }

    public String articleOptionsVersion(long actor, Long task, String type, String org) {
        begin(actor);
        var d = authorization.currentNow(actor);
        return QueryBoundCursor.fingerprint(Arrays.asList(actor, task, type, org, task == null ? null : taskTarget(task), persons.epoch(), d.authorizationVersion(), d.catalogVersion(), duties.encode(sources(actor, "LEARNING_MANAGE"))));
    }

    public String audienceVersion(long actor, long task) {
        begin(actor);
        var d = authorization.currentNow(actor);
        String value = persons.epoch() + "|" + d.authorizationVersion() + "|" + d.catalogVersion() + "|" + taskTarget(task) + "|" + sources(actor, "LEARNING_MANAGE");
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException(failure);
        }
    }

    @Override
    public List<TaskRecipient> resolve(long actor, long task, TaskAudience audience) {
        begin(actor);
        if (audience == null) throw invalid("audience");
        var at = now();
        var target = taskTarget(task);
        var candidates = sources(actor, "LEARNING_MANAGE", "learning-task:assign").stream().filter(s -> covers(selection(s).target(), target)).toList();
        var people = new TreeSet<>(audience.personIds());
        var accounts = new TreeSet<Long>();
        for (var id : audience.accountUserIds())
            try {
                long value = Long.parseLong(id);
                if (value <= 0 || !Long.toString(value).equals(id)) throw new NumberFormatException();
                accounts.add(value);
            } catch (NumberFormatException failure) {
                throw missing();
            }
        for (var filter : audience.filters()) {
            if (!filter.identityIds().isEmpty()) throw unavailable(Dependency.PERSON_RESOLVER);
            personFact(() -> {
                persons.requireDevelopmentStages(filter.developmentStageIds());
                return null;
            });
            var pool = new TreeSet<String>();
            if (filter.organizationIds().isEmpty()) pool.addAll(persons.people());
            else for (var org : filter.organizationIds()) pool.addAll(personFact(() -> persons.rosterMembers(org, at)));
            if (!filter.developmentStageIds().isEmpty()) {
                var stages = Set.copyOf(filter.developmentStageIds());
                var matched = personFact(() -> persons.filterRoster(List.copyOf(pool), null, stages, at));
                pool.retainAll(new HashSet<>(matched));
            }
            if (!filter.cohortIds().isEmpty())
                pool.removeIf(person -> {
                    var cohort = personFact(() -> persons.currentCohort(person));
                    return cohort == null || !filter.cohortIds().contains(cohort);
                });
            if (!filter.admissionYears().isEmpty() || !filter.excludedAdmissionYears().isEmpty()) {
                var years = personFact(() -> persons.admissionYears(List.copyOf(pool)));
                pool.removeIf(person -> {
                    var year = years.get(person);
                    return year == null || filter.excludedAdmissionYears().contains(year)
                            || !filter.admissionYears().isEmpty() && !filter.admissionYears().contains(year);
                });
            }
            people.addAll(pool);
        }
        if (audience.authorizedScopeId() != null) {
            var source = candidates.stream().filter(c -> c.id().equals(audience.authorizedScopeId())).findFirst().orElseThrow(LearningTaskProblems::missing);
            people.addAll(expand(audience(selection(source)), at));
        }
        if (people.size() + accounts.size() > 1000) throw invalid("audience");
        boolean covered = audience.authorizedScopeId() == null && authorization.currentNow(actor).managementOwner("LEARNING_TASK", "learning-task:assign") != null;
        for (var candidate : candidates) {
            if (audience.authorizedScopeId() != null && !candidate.id().equals(audience.authorizedScopeId())) continue;
            var ceilings = audience(selection(candidate));
            if (peopleCovered(people, ceilings, at) && accounts.stream().allMatch(user -> accountCovered(user, ceilings, at))) {
                covered = true;
                break;
            }
        }
        if (!covered) throw missing();
        var subjects = new ArrayList<AssignmentSubject>();
        for (var person : people) subjects.add(AssignmentSubject.person(person));
        for (var account : accounts) subjects.add(AssignmentSubject.account(account));
        var resolved = responsibilities.recipients(subjects).stream()
                .sorted(Comparator.comparing(r -> r.subject().key())).toList();
        var context = (Context) TransactionSynchronizationManager.getResource(contextKey);
        var resolution = new Resolution(task, audience, resolved);
        if (context != null && !context.resolutions.contains(resolution)) context.resolutions.add(resolution);
        return resolved;
    }

    public void finish(long actor, boolean user) {
        begin(actor);
        accounts.require(actor);
        if (user) return;
        var c = (Context) TransactionSynchronizationManager.getResource(contextKey);
        if (c != null) {
            for (var check : c.checks) {
                var d = authorization.currentNow(actor);
                if (!LearningTaskAuthorizationPolicy.permissions(check.action()).stream().allMatch(p -> d.allows(p, "LEARNING_TASK")))
                    throw missing();
                if (check.task() != null) requireTask(actor, check.action(), check.task());
            }
        }
        if (c != null) {
            for (var target : c.creations) requireCreation(actor, target);
        }
        if (c != null) {
            for (var r : List.copyOf(c.resolutions))
                if (!r.users().equals(resolve(actor, r.task(), r.audience()))) throw conflict("preview-stale");
        }
    }
}
