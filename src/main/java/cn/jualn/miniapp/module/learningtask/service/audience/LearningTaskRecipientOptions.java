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
                var rows = candidates.candidates("ACCOUNT".equals(type), ceilings, orgs, stages, q, last == null ? after : last, size + 1, persons.now());
                scanMore = rows.size() > size;
                more = scanMore;
                for (var row : rows.stream().limit(size).toList()) {
                    last = row.id();
                    if (excluded.contains(row.id()) || !scopes.optionCovered(type, row.id(), ceilings)) continue;
                    if ("ACCOUNT".equals(type) && row.personId() != null && !row.personId().equals(responsibilities.accountPerson(Long.parseLong(row.id()))))
                        continue;
                    List<Organization> organizations = new ArrayList<>();
                    Stage stage = null;
                    if (row.personId() != null) {
                        var positive = persons.positiveOrganizations(row.personId(), persons.now());
                        if (!orgs.isEmpty() && positive.stream().noneMatch(orgs::contains)) continue;
                        for (String o : positive)
                            if (platform || visibleOrgs.contains(o))
                                organizations.add(new Organization(o, persons.organizationName(o)));
                        String stageId = displayStage(row.personId(), !stages.isEmpty());
                        if (!stages.isEmpty() && !stages.contains(stageId)) continue;
                        stage = catalog.value().stages().stream().filter(s -> s.stageId().equals(stageId) && catalog.confirmed(s.stageId())).map(s -> new Stage(s.stageId(), s.displayName())).findFirst().orElse(null);
                    }
                    var recipient = responsibilities.recipient("PERSON".equals(type) ? AssignmentSubject.person(row.id()) : AssignmentSubject.account(Long.parseLong(row.id())));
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

    private String displayStage(String person, boolean required) {
        return required ? persons.developmentStage(person, persons.now())
                : persons.developmentStageForDisplay(person, persons.now());
    }
}
