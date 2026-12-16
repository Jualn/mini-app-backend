package cn.jualn.miniapp.module.person.service.roster;

import cn.jualn.miniapp.module.authorization.service.access.TransactionalAuthorization;
import cn.jualn.miniapp.module.person.entity.QualificationRows;
import cn.jualn.miniapp.module.person.mapper.ManagedPersonMapper;
import cn.jualn.miniapp.module.person.mapper.PersonMapper;
import cn.jualn.miniapp.module.person.mapper.QualificationMapper;
import cn.jualn.miniapp.module.person.model.roster.RosterImportModels.ParsedRow;
import cn.jualn.miniapp.module.person.model.roster.RosterImportModels.Resolution;
import cn.jualn.miniapp.module.person.model.roster.RosterImportModels;
import cn.jualn.miniapp.module.person.service.facts.PersonFactReaders;
import cn.jualn.miniapp.module.person.service.facts.PersonReadContext;
import cn.jualn.miniapp.module.person.service.profile.ManagedPersonAccess;
import cn.jualn.miniapp.module.person.service.profile.ManagedPersonIdentifierService;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.problem;

/**
 * Read-only matching for manual registration and workbook rows. Use the caller's gated snapshot;
 * a visible candidate or a previous preview does not establish either identity or permission to write.
 */
@Component
@RequiredArgsConstructor
class PartyPersonnelMatching {
    private final PartyPersonnelCorrections corrections;
    private final QualificationMapper mapper;
    private final PersonMapper facts;
    private final ManagedPersonMapper managed;
    private final ManagedPersonIdentifierService identifiers;
    private final TransactionalAuthorization accounts;
    private final PartyRosterEntries entries;
    private final PersonFactReaders readers;
    private final ManagedPersonAccess personAccess;

    record ClassifiedRow(Resolution view, String reason) {}

    RosterImportModels.PersonnelMatch personnelMatch(ParsedRow input, Resolution resolution, String selected,
                                                   PersonReadContext context, String organization) {
        if ("BLOCKED".equals(resolution.outcome()))
            return new RosterImportModels.PersonnelMatch("UNRESOLVED", null, input.errors().isEmpty() ? "UNRESOLVED" : "INVALID_ROW");
        var person = registrationPerson(input.values().studentNumber(), selected);
        if (person == null) return new RosterImportModels.PersonnelMatch("CREATE", null, null);
        boolean member = "KEEP".equals(resolution.membershipAction());
        var outcome = member ? "ALREADY_MEMBER" : "REUSE";
        if (!member && !"PERSON_AUTHORIZED".equals(resolution.visibility()))
            return new RosterImportModels.PersonnelMatch(outcome, null, null);

        var profile = managed.profile(person);
        var registration = managed.registration(person);
        var identity = readers.identity(person, context);
        var current = new java.util.LinkedHashMap<String, Object>();
        current.put("realName", profile.getRealName());
        var majorClass = registration == null ? null : registration.getMajorClass();
        current.put("majorClass", majorClass);
        if ("ACTIVE".equals(identity.status())) current.put("stageId", identity.stageId());
        var year = facts.admissionYear(person);
        if (year != null) current.put("admissionYear", year);
        if (current.containsKey("stageId")) {
            facts.experiences(person).stream().filter(x -> x.endedBefore() == null && x.stageId().equals(identity.stageId()))
                    .findFirst().ifPresent(x -> {
                        if (x.effectiveOn() != null) current.put("stageEffectiveOn", x.effectiveOn());
                        if (x.cohortId() != null && organization.equals(facts.cohort(x.cohortId()).organizationId()))
                            current.put("cohortId", x.cohortId());
                    });
        }
        boolean differs = input.admissionYear() != null && !input.admissionYear().equals(year)
                || input.cohortId() != null && !input.cohortId().equals(current.get("cohortId"))
                || input.stageEffectiveOn() != null && !input.stageEffectiveOn().equals(current.get("stageEffectiveOn"))
                || input.stageId() != null && !java.util.Objects.equals(input.stageId(), current.get("stageId"))
                || input.values().majorClass() != null && !input.values().majorClass().equals(majorClass);
        return new RosterImportModels.PersonnelMatch(differs ? "DIFFERS" : outcome, current, null);
    }

    RosterImportModels.PersonnelMatch workbookMatch(long actor, String organization, ParsedRow input,
                                                         ClassifiedRow classification, PersonReadContext context) {
        var view = classification.view();
        var match = personnelMatch(input, view, null, context, organization);
        if (!input.errors().isEmpty()) return match;
        if ("BLOCKED".equals(view.outcome())
                && !Set.of("NAME_MISMATCH", "POTENTIAL_DUPLICATE").contains(
                        classification.reason() == null ? "" : classification.reason())) return match;

        var person = identifiers.rosterPerson(input.values().studentNumber());
        if (person != null) {
            var editable = corrections.editable(actor, organization, person, context);
            if (editable.isEmpty()) return match;
            if ("NAME_MISMATCH".equals(classification.reason())) {
                return new RosterImportModels.PersonnelMatch("DIFFERS", Map.of("realName", managed.profile(person).getRealName()),
                        null, person, editable, null, currentRegisteredCycle(organization, person, context.evaluatedAt()));
            }
            return new RosterImportModels.PersonnelMatch(match.outcome(), match.current(), match.issue(), person, editable, null, currentRegisteredCycle(organization, person, context.evaluatedAt()));
        }
        if (!"POTENTIAL_DUPLICATE".equals(classification.reason())) return match;
        var candidates = namedCandidates(actor, input.values().realName(), context.evaluatedAt()).stream().limit(20)
                .filter(candidate -> corrections.editable(actor, organization, candidate.personId(), context).contains("studentNumber"))
                .map(candidate -> new RosterImportModels.PersonnelCandidate(candidate.personId(), candidate.realName(),
                        currentRegisteredCycle(organization, candidate.personId(), context.evaluatedAt()))).toList();
        return candidates.isEmpty() ? match
                : new RosterImportModels.PersonnelMatch("UNRESOLVED", null, match.issue(), null, null, candidates, null);
    }

    Resolution resolution(long actor, QualificationRows.Import source, ParsedRow input, LocalDateTime at) {
        return classify(actor, source, input, at).view();
    }

    ClassifiedRow classify(long actor, QualificationRows.Import source, ParsedRow input, LocalDateTime at) {
        var result = classify(actor, source.getOrganizationId(), source.getNamespace(), input, null, at);
        var view = result.view();
        if ("READY".equals(view.outcome()) && registrationPerson(input.values().studentNumber(), null) == null) {
            var candidates = namedCandidates(actor, input.values().realName(), at);
            if (candidates.size() > 20 || candidates.stream().anyMatch(candidate -> !hasTrustedNumber(candidate.personId())))
                return new ClassifiedRow(new Resolution(view.visibility(), "BLOCKED", "BLOCKED", null, null, "BLOCKED"), "POTENTIAL_DUPLICATE");
        }
        return result;
    }

    Resolution matchRegistration(long actor, String organization, ParsedRow input, String selectedPerson, LocalDateTime at) {
        return classify(actor, organization, identifiers.rosterNamespace(), input, selectedPerson, at).view();
    }

    private ClassifiedRow classify(long actor, String organization, String namespace, ParsedRow input,
                                   String selectedPerson, LocalDateTime at) {
        boolean directory = personAccess.optionalDirectoryRead(actor, at);
        String person = selectedPerson;
        boolean blocked = !input.errors().isEmpty() || !java.util.Objects.equals(namespace, identifiers.rosterNamespace());
        String reason = null;
        try {
            if (!blocked && input.values().studentNumber() != null) {
                var numbered = identifiers.rosterPerson(input.values().studentNumber());
                if (selectedPerson != null && !selectedPerson.equals(numbered)) {
                    blocked = true;
                    reason = "IDENTIFIER_CONFLICT";
                } else person = numbered;
            }
        } catch (cn.jualn.miniapp.common.exception.ContractProblemException e) {
            if (e.getStatus() != HttpStatus.CONFLICT) throw e;
            blocked = true;
            reason = "IDENTIFIER_CONFLICT";
        }

        boolean readable = directory;
        if (person != null && !readable) readable = personAccess.optionalRead(actor, person, at);
        boolean present = person != null && facts.memberships(person).stream().anyMatch(m ->
                organization.equals(m.getOrganizationId()) && !m.getValidFrom().isAfter(at)
                        && (m.getValidUntil() == null || m.getValidUntil().isAfter(at)));
        boolean sourceExists = false;
        if (person != null) {
            if (!input.values().realName().equals(managed.profile(person).getRealName())) {
                blocked = true;
                reason = "NAME_MISMATCH";
            }
            if (managed.everBound(person, actor)) blocked = true;
            if (!present && facts.memberships(person).stream().anyMatch(m ->
                    organization.equals(m.getOrganizationId()) && m.getValidFrom().isAfter(at))) {
                blocked = true;
                reason = "LOCAL_MEMBERSHIP_CONFLICT";
            }
            for (var previous : input.values().studentNumber() == null ? List.<QualificationRows.Entry>of()
                    : mapper.byStudent(entries.digest(input.values().studentNumber()))) {
                if (!organization.equals(previous.getOrganizationId())) continue;
                sourceExists = true;
                entries.values(previous);
                if (!person.equals(previous.getPersonId())) {
                    blocked = true;
                    if (reason == null) reason = "SOURCE_CONFLICT";
                }
            }
        }

        return new ClassifiedRow(new Resolution(
                readable ? "PERSON_AUTHORIZED" : "LOCAL_ONLY",
                blocked ? "BLOCKED" : "READY",
                blocked ? "BLOCKED" : present ? "KEEP" : "ADD",
                readable ? (blocked ? "BLOCKED" : person == null ? "CREATE" : "REUSE") : null,
                readable ? person : null,
                blocked ? "BLOCKED" : sourceExists ? "KEEP" : "CREATE"), reason);
    }

    String currentRegisteredCycle(String organization, String person, LocalDateTime at) {
        var current = facts.partyMembers(new PersonMapper.PartyMembers(organization, at, null, null, person, 2, 0));
        if (current.size() != 1) throw problem(HttpStatus.CONFLICT, "person-plan-stale");
        return current.get(0).membershipId();
    }

    String namespace() { return identifiers.rosterNamespace(); }

    String registrationPerson(String number, String selected) {
        return selected == null && number != null ? identifiers.rosterPerson(number) : selected;
    }

    List<PersonMapper.PartyNamedCandidate> namedCandidates(long actor, String name, LocalDateTime at) {
        var decision = accounts.current(actor, at);
        return facts.partyNamedCandidates(new PersonMapper.PartyNamedCandidates(RosterAccess.platform(decision),
                RosterAccess.organizationIds(decision), at, name));
    }

    boolean hasTrustedNumber(String person) {
        return managed.identifiers(person).stream().anyMatch(value -> namespace().equals(value.getNamespace())
                && "ACTIVE".equals(value.getStatus()) && "VERIFIED".equals(value.getVerification()));
    }
}
