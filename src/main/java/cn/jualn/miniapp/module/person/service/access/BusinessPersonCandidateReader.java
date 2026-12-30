package cn.jualn.miniapp.module.person.service.access;

import cn.jualn.miniapp.module.person.mapper.PersonBusinessMapper;
import cn.jualn.miniapp.module.person.service.profile.ManagedPersonIdentifierService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import cn.jualn.miniapp.common.time.PlatformTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static cn.jualn.miniapp.module.person.PersonProblems.unavailable;

/** Person-owned minimal facts for an already authorized business selection of current members. */
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class BusinessPersonCandidateReader {
    private final PersonBusinessMapper mapper;
    private final ManagedPersonIdentifierService identifiers;

    public record Candidate(String personId, String displayName, String stageId, String cohortId,
                            Integer cohortNumber, Integer admissionYear, String majorClass) {}

    public String matchingStudentPerson(String keyword) {
        return identifiers.matchingBusinessStudentPerson(keyword);
    }

    /** Call only after the business owner resolves eligibility in this precise organization's Person snapshot. */
    public Map<String, Candidate> candidates(String organization, List<PersonBusinessScopes.BusinessMember> members, LocalDateTime at) {
        if (members.isEmpty()) return Map.of();
        if (members.size() > 100) throw new IllegalArgumentException("Bounded business candidate window required");
        var persons = members.stream().map(PersonBusinessScopes.BusinessMember::personId).toList();
        var stages = new HashMap<String, String>();
        for (var member : members) stages.put(member.personId(), member.stageId());
        var rows = mapper.businessCandidateFacts(persons, organization, at,
                PlatformTime.fromUtc(at).toLocalDate());
        var result = new HashMap<String, Candidate>();
        for (var row : rows) {
            if (!persons.contains(row.personId())) throw unavailable();
            if (!knownText(row.displayName(), 200)) continue;
            String stage = stages.get(row.personId());
            boolean cohort = stage != null && stage.equals(row.cohortStage()) && knownText(row.cohortId(), 128)
                    && row.cohortNumber() != null && row.cohortNumber() > 0;
            Integer year = row.admissionYear();
            if (year != null && (year < 1000 || year > 9999)) year = null;
            if (result.put(row.personId(), new Candidate(row.personId(), row.displayName(), stage,
                    cohort ? row.cohortId() : null, cohort ? row.cohortNumber() : null,
                    year, knownText(row.majorClass(), 200) ? row.majorClass() : null)) != null) throw unavailable();
        }
        return Map.copyOf(result);
    }

    private static boolean knownText(String value, int max) {
        return value != null && !value.isBlank() && value.length() <= max;
    }
}
