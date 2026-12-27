package cn.jualn.miniapp.module.learningtask.service.audience;

import cn.jualn.miniapp.module.authorization.model.UnifiedModels.Target;
import cn.jualn.miniapp.module.learningtask.model.AssignmentSubject;
import cn.jualn.miniapp.module.learningtask.mapper.LearningTaskSliceMapper.RecipientSearch;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems;
import org.springframework.http.HttpStatus;
import cn.jualn.miniapp.module.learningtask.service.access.LearningTaskScopePolicy;
import cn.jualn.miniapp.module.learningtask.service.audience.LearningTaskRecipientOptions.Display;
import cn.jualn.miniapp.module.learningtask.service.audience.LearningTaskRecipientOptions.Organization;
import cn.jualn.miniapp.module.learningtask.service.audience.LearningTaskRecipientOptions.Stage;
import cn.jualn.miniapp.module.person.service.access.LearningRecipientReader;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.person.service.facts.PersonCatalog;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Current, operation-scoped recipient summaries for assignment and preview reads. */
@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.REPEATABLE_READ)
public class LearningTaskRecipientDisplays {
    private final LearningTaskScopePolicy scopes;
    private final PersonBusinessScopes persons;
    private final PersonCatalog catalog;
    private final LearningRecipientReader names;

    public Map<String, Display> assignments(long actor, long task, List<AssignmentSubject> subjects) {
        return read(subjects, scopes.selectedRecipientCeilings(actor, task), false);
    }

    public RecipientSearch search(long actor, long task, String keyword) {
        List<Target> ceilings = scopes.assignmentSearchCeilings(actor, task);
        boolean platform = ceilings.stream().anyMatch(target -> "PLATFORM".equals(target.type()));
        var personIds = ceilings.stream().filter(target -> "PERSON".equals(target.type())).map(Target::personId).distinct().toList();
        var organizationIds = ceilings.stream().filter(target -> "ORGANIZATION".equals(target.type())).map(Target::organizationId).distinct().toList();
        String studentPerson = null;
        if (platform || !personIds.isEmpty() || !organizationIds.isEmpty()) {
            try {
                studentPerson = names.matchingStudentPerson(keyword);
            } catch (ContractProblemException failure) {
                if (failure.getStatus() == HttpStatus.SERVICE_UNAVAILABLE) {
                    var problem = LearningTaskProblems.unavailable(LearningTaskProblems.Dependency.PERSON_RESOLVER);
                    problem.initCause(failure);
                    throw problem;
                }
                throw failure;
            }
        }
        return new RecipientSearch(keyword, studentPerson, platform, personIds, organizationIds, scopes.assignmentSearchAt());
    }

    public Map<String, Display> previews(long actor, long task, List<AssignmentSubject> subjects) {
        return read(subjects, scopes.previewRecipientCeilings(actor, task), true);
    }

    private Map<String, Display> read(List<AssignmentSubject> subjects, List<Target> ceilings, boolean preview) {
        var distinct = subjects.stream().distinct().toList();
        var covered = scopes.coveredRecipients(distinct, ceilings, preview);
        var disclosed = distinct.stream().filter(subject -> covered.contains(subject.key())).toList();
        var personNames = names(false, disclosed);
        var accountNames = names(true, disclosed);
        boolean platform = ceilings.stream().anyMatch(target -> "PLATFORM".equals(target.type()));
        var visibleOrganizations = ceilings.stream().filter(target -> "ORGANIZATION".equals(target.type()))
                .map(Target::organizationId).distinct().sorted().toList();
        var people = disclosed.stream().map(subject -> "PERSON".equals(subject.type())
                ? personNames.get(subject.personId()) : accountNames.get(subject.userId()))
                .filter(name -> name != null && displayable(name.name(), 120))
                .map(LearningRecipientReader.Item::personId).filter(java.util.Objects::nonNull).distinct().toList();
        var at = persons.now();
        var positive = platform || !visibleOrganizations.isEmpty()
                ? persons.positiveOrganizationFacts(people, at) : Map.<String, List<cn.jualn.miniapp.module.person.api.OrganizationFact>>of();
        var stageIds = persons.developmentStages(people, at, false);
        var result = new LinkedHashMap<String, Display>();
        for (var subject : disclosed) {
            var name = "PERSON".equals(subject.type())
                    ? personNames.get(subject.personId()) : accountNames.get(subject.userId());
            if (name == null || !displayable(name.name(), 120)) continue;
            var organizations = new ArrayList<Organization>();
            Stage stage = null;
            if (name.personId() != null) {
                if (platform || !visibleOrganizations.isEmpty()) {
                    for (var organization : positive.getOrDefault(name.personId(), List.of())) {
                        if ((platform || visibleOrganizations.contains(organization.organizationId())) && organizations.size() < 100) {
                            organizations.add(new Organization(organization.organizationId(), organization.name()));
                        }
                    }
                }
                String stageId = stageIds.get(name.personId());
                stage = catalog.value().stages().stream()
                        .filter(candidate -> candidate.stageId().equals(stageId) && catalog.confirmed(candidate.stageId()))
                        .map(candidate -> new Stage(candidate.stageId(), candidate.displayName()))
                        .findFirst().orElse(null);
            }
            String disambiguation = displayable(name.disambiguation(), 200) ? name.disambiguation() : null;
            result.put(subject.key(), new Display(name.name(), List.copyOf(organizations), stage, disambiguation));
        }
        return Map.copyOf(result);
    }

    private Map<String, LearningRecipientReader.Item> names(boolean account, List<AssignmentSubject> subjects) {
        var ids = subjects.stream()
                .filter(subject -> account ? subject.userId() != null : subject.personId() != null)
                .map(subject -> account ? subject.userId() : subject.personId())
                .distinct().toList();
        var result = new LinkedHashMap<String, LearningRecipientReader.Item>();
        for (int start = 0; start < ids.size(); start += 50) {
            var batch = ids.subList(start, Math.min(start + 50, ids.size()));
            result.putAll(names.selectedNames(account, batch).stream()
                    .collect(Collectors.toMap(LearningRecipientReader.Item::id, Function.identity())));
        }
        return result;
    }

    private static boolean displayable(String value, int maximum) {
        return value != null && !value.isBlank() && value.codePointCount(0, value.length()) <= maximum;
    }
}
