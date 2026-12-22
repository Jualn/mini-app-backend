package cn.jualn.miniapp.module.learningtask.service.audience;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.pagination.QueryBoundCursor;
import cn.jualn.miniapp.module.authorization.model.UnifiedModels.Target;
import cn.jualn.miniapp.module.learningtask.model.AssignmentSubject;
import cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.Dependency;
import cn.jualn.miniapp.module.learningtask.service.access.LearningTaskAuthorizationPolicy;
import cn.jualn.miniapp.module.learningtask.service.access.LearningTaskScopePolicy;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAction;
import cn.jualn.miniapp.module.learningtask.service.assignment.LearningTaskResponsibilities;
import cn.jualn.miniapp.module.person.service.access.LearningRecipientReader;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.person.service.facts.PersonCatalog;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.invalid;
import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.missing;
import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.unavailable;

@Service
@RequiredArgsConstructor
public class LearningTaskRecipientOptions {
    private final LearningTaskAuthorizationPolicy authorization;
    private final LearningTaskScopePolicy scopes;
    private final PersonBusinessScopes persons;
    private final PersonCatalog catalog;
    private final LearningTaskResponsibilities responsibilities;
    private final LearningRecipientReader candidates;

    public record Organization(String organizationId, String displayName) {
    }

    public record Stage(String stageId, String displayName) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Display(String displayName, List<Organization> organizations, Stage developmentStage,
                          String disambiguation) {
        public Display(String displayName, List<Organization> organizations, Stage developmentStage) {
            this(displayName, organizations, developmentStage, null);
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Option(String type, String id, Display display, boolean selectable, String unavailableReason) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Page(List<Option> items, String nextCursor, boolean fixedSelectionSupported) {
        public Page(List<Option> items, String nextCursor) { this(items, nextCursor, true); }
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public Page list(Long task, String targetType, String org, String type, String q, List<String> orgs, List<String> stages, String cursor, int size) {
        return list(task, targetType, org, type, q, orgs, stages, cursor, size, false, List.of(), false);
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public Page list(Long task, String targetType, String org, String type, String q, List<String> orgs, List<String> stages,
                     String cursor, int size, boolean selectableOnly, List<String> excluded, boolean completeOrganization) {
        long actor = authorization.authorize(TaskAction.READ, task, null);
        Target target = scopes.optionTarget(actor, task, targetType, org);
        if (type == null || !Set.of("PERSON", "ACCOUNT", "ORGANIZATION", "DEVELOPMENT_STAGE").contains(type) || size < 1 || size > 50 ||
                q != null && (q.isBlank() || q.codePointCount(0, q.length()) > 120)) throw invalid("query");
        validateIds(orgs);
        validateIds(stages);
        if (excluded.size() > 1000 || new HashSet<>(excluded).size() != excluded.size() ||
                excluded.stream().anyMatch(id -> id == null || id.isBlank() || id.length() > 128)) throw invalid("excludePersonIds");
        if ((!excluded.isEmpty() && !"PERSON".equals(type)) ||
                (selectableOnly && !Set.of("PERSON", "ACCOUNT").contains(type))) throw invalid("query");
        if (completeOrganization && (!"PERSON".equals(type) || orgs.size() != 1 || !stages.isEmpty() || q != null || selectableOnly || !excluded.isEmpty()))
            throw invalid("completeOrganization");
        if (!Set.of("PERSON", "ACCOUNT").contains(type) && (!orgs.isEmpty() || !stages.isEmpty()))
            throw invalid("query");
        var ceilings = scopes.optionCeilings(actor, target, scopes.draftOptions(task));
        if (ceilings.isEmpty()) throw missing();
        boolean platform = ceilings.stream().anyMatch(t -> "PLATFORM".equals(t.type()));
        var visibleOrgs = ceilings.stream().filter(t -> "ORGANIZATION".equals(t.type())).map(Target::organizationId).distinct().sorted().toList();
        if (!platform && !visibleOrgs.containsAll(orgs)) throw missing();
        for (String requested : orgs) persons.requireOrganization(requested);
        persons.requireDevelopmentStages(stages);
        if (completeOrganization) requireCompleteRoster(orgs.get(0));
        String authorityBinding = scopes.articleOptionsVersion(actor, task, targetType, org);
        String context = QueryBoundCursor.fingerprint(Arrays.asList("learning-recipients-v1", type, q, orgs, stages, authorityBinding, selectableOnly, excluded, completeOrganization));
        String after = QueryBoundCursor.decode(cursor, context);
        List<Option> result = new ArrayList<>();
        String last = null;
        boolean more = false;
        if (Set.of("PERSON", "ACCOUNT").contains(type)) {
            boolean scanMore;
            do {
                int capacity = size - result.size();
                var rows = candidates.candidates("ACCOUNT".equals(type), ceilings, orgs, stages, q, last == null ? after : last, capacity + 1, persons.now());
                scanMore = rows.size() > capacity;
                more = scanMore;
                var pageRows = rows.stream().limit(capacity).toList();
                var covered = scopes.coveredRecipients(pageRows.stream().filter(row -> !excluded.contains(row.id()))
                        .map(row -> subject(type, row.id())).toList(), ceilings, true);
                var eligible = pageRows.stream()
                        .filter(row -> covered.contains(subject(type, row.id()).key()))
                        .filter(row -> !"ACCOUNT".equals(type) || row.personId() == null ||
                                row.personId().equals(responsibilities.accountPerson(Long.parseLong(row.id())))).toList();
                var at = persons.now();
                var positive = persons.positiveOrganizationFacts(eligible.stream().map(LearningRecipientReader.Item::personId)
                        .filter(Objects::nonNull).distinct().toList(), at);
                var inOrganizations = eligible.stream().filter(row -> row.personId() == null || orgs.isEmpty() ||
                        positive.getOrDefault(row.personId(), List.of()).stream().anyMatch(o -> orgs.contains(o.organizationId()))).toList();
                var stageIds = persons.developmentStages(inOrganizations.stream().map(LearningRecipientReader.Item::personId)
                        .filter(Objects::nonNull).distinct().toList(), at, !stages.isEmpty());
                var eligibleRows = inOrganizations.stream().filter(row -> row.personId() == null || stages.isEmpty() ||
                        stageIds.get(row.personId()) != null && stages.contains(stageIds.get(row.personId()))).toList();
                var available = responsibilities.recipients(eligibleRows.stream().map(row -> subject(type, row.id())).toList())
                        .stream().collect(Collectors.toMap(r -> r.subject().key(), Function.identity()));
                var allowed = eligibleRows.stream().map(LearningRecipientReader.Item::id).collect(Collectors.toSet());
                for (var row : pageRows) {
                    last = row.id();
                    if (!allowed.contains(row.id())) continue;
                    var organizations = new ArrayList<Organization>();
                    Stage stage = null;
                    if (row.personId() != null) {
                        for (var o : positive.getOrDefault(row.personId(), List.of()))
                            if (platform || visibleOrgs.contains(o.organizationId()))
                                organizations.add(new Organization(o.organizationId(), o.name()));
                        String stageId = stageIds.get(row.personId());
                        stage = catalog.value().stages().stream().filter(s -> s.stageId().equals(stageId) && catalog.confirmed(s.stageId())).map(s -> new Stage(s.stageId(), s.displayName())).findFirst().orElse(null);
                    }
                    var recipient = available.get(subject(type, row.id()).key());
                    String reason = "AVAILABLE".equals(recipient.availability()) ? null : recipient.availability();
                    String name = row.name();
                    if (name == null || name.isBlank()) {
                        name = "名称暂不可用";
                        reason = "NAME_UNAVAILABLE";
                    }
                    if (selectableOnly && reason != null) continue;
                    result.add(new Option(type, row.id(), new Display(name, organizations, stage, "NAME_UNAVAILABLE".equals(reason) ? null : row.disambiguation()), reason == null, reason));
                    if (result.size() == size) {
                        more = scanMore || !row.id().equals(rows.get(rows.size() - 1).id());
                        break;
                    }
                }
            } while ((selectableOnly || !excluded.isEmpty()) && scanMore && result.size() < size);
        } else if ("ORGANIZATION".equals(type)) {
            var rows = candidates.organizations(platform, visibleOrgs, q, after, size + 1);
            more = rows.size() > size;
            for (var row : rows.stream().limit(size).toList()) {
                last = row.id();
                result.add(new Option(type, row.id(), new Display(row.name(), List.of(), null), true, null));
            }
        } else {
            var directory = new ArrayList<Option>();
            if (!ceilings.isEmpty()) for (var s : catalog.value().stages())
                if (catalog.confirmed(s.stageId()))
                    directory.add(new Option(type, s.stageId(), new Display(s.displayName(), List.of(), null), true, null));
            var filtered = directory.stream().filter(o -> after == null || o.id().compareTo(after) > 0).filter(o -> q == null || o.display().displayName().contains(q)).sorted(Comparator.comparing(Option::id)).limit(size + 1).toList();
            more = filtered.size() > size;
            result.addAll(filtered.stream().limit(size).toList());
            if (!result.isEmpty()) last = result.get(result.size() - 1).id();
        }
        if (completeOrganization) requireCompleteRoster(orgs.get(0));
        scopes.finish(actor, false);
        if (!Objects.equals(authorityBinding, scopes.articleOptionsVersion(actor, task, targetType, org)))
            throw missing();
        return new Page(List.copyOf(result), more && last != null ? QueryBoundCursor.encode(last, context) : null);
    }

    private void validateIds(List<String> ids) {
        if (ids.size() > 100 || new HashSet<>(ids).size() != ids.size() || ids.stream().anyMatch(id -> id == null || id.isBlank() || id.length() > 128))
            throw invalid("query");
    }

    private void requireCompleteRoster(String organization) {
        try {
            persons.requireRoster(organization, persons.now());
        } catch (ContractProblemException failure) {
            if (failure.getStatus().value() != 503) throw failure;
            var problem = unavailable(Dependency.PERSON_RESOLVER);
            problem.initCause(failure);
            throw problem;
        }
    }

    private AssignmentSubject subject(String type, String id) {
        return "PERSON".equals(type) ? AssignmentSubject.person(id) : AssignmentSubject.account(Long.parseLong(id));
    }
}
