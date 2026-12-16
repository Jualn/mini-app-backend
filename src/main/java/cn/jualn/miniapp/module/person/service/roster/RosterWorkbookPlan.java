package cn.jualn.miniapp.module.person.service.roster;

import cn.jualn.miniapp.module.authorization.service.access.TransactionalAuthorization;
import cn.jualn.miniapp.module.person.entity.QualificationRows;
import cn.jualn.miniapp.module.person.mapper.ManagedPersonMapper;
import cn.jualn.miniapp.module.person.mapper.PersonMapper;
import cn.jualn.miniapp.module.person.mapper.QualificationMapper;
import cn.jualn.miniapp.module.person.model.roster.PersonnelWorkbook;
import cn.jualn.miniapp.module.person.model.roster.RosterImportCommand;
import cn.jualn.miniapp.module.person.model.roster.RosterImportModels.ParsedRow;
import cn.jualn.miniapp.module.person.model.roster.RosterImportModels.RowError;
import cn.jualn.miniapp.module.person.model.roster.RosterImportResults;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.person.service.facts.PersonReadContext;
import cn.jualn.miniapp.module.person.service.profile.ManagedPersonIdentifierService;
import cn.jualn.miniapp.module.person.service.support.PersonPrivateData;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.conflict;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.encode;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.invalid;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.mask;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.problem;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.text;

/**
 * Recomputes dependencies, selected rows, corrections and reverse-review decisions from current facts.
 * Neither saves a preview nor applies a row. The owning use case supplies its transaction and context;
 * confirmation must select again under the exclusive gate, even for a plan previously shown to the actor.
 */
@Component
@RequiredArgsConstructor
class RosterWorkbookPlan {
    private final PartyPersonnelCorrections corrections;
    private final QualificationMapper mapper;
    private final PersonMapper facts;
    private final ManagedPersonMapper managed;
    private final ManagedPersonIdentifierService identifiers;
    private final TransactionalAuthorization accounts;
    private final PartyRosterEntries entries;
    private final RosterAccess access;
    private final PersonPrivateData secrets;
    private final PersonBusinessScopes businessScopes;
    private final PartyPersonnelMatching matching;

    record WorkbookCorrection(String person, Map<String, String> fields) {}

    record WorkbookSelection(List<ParsedRow> selected, Set<Integer> skipped, List<MissingMember> reverse,
                                     java.util.Map<String, RosterImportCommand.MissingMemberDecision> decisions) {}

    Map<Integer, WorkbookCorrection> workbookCorrections(long actor, String organization, List<ParsedRow> parsed,
            List<PersonnelWorkbook.RowCorrection> decisions, PersonReadContext context) {
        var result = new HashMap<Integer, WorkbookCorrection>();
        if (decisions == null) return result;
        if (decisions.size() > parsed.size()) throw invalid("workbook/corrections");
        var inputs = parsed.stream().collect(java.util.stream.Collectors.toMap(ParsedRow::rowNumber, input -> input));
        var people = new java.util.HashSet<String>();
        for (var decision : decisions) {
            if (decision == null) throw invalid("workbook/corrections");
            var input = inputs.get(decision.rowNumber());
            if (input == null || !input.errors().isEmpty() || result.containsKey(decision.rowNumber()))
                throw invalid("workbook/corrections");
            var person = text(decision.personId(), 128, "personId");
            if (!people.add(person)) throw invalid("workbook/corrections");
            var fields = corrections.prepare(actor, organization, person, decision.fields(), context);
            var values = input.values();
            var owner = identifiers.rosterPerson(values.studentNumber());
            var profile = managed.profile(person);
            if (owner == null) {
                if (!values.studentNumber().equals(fields.get("studentNumber")) || !profile.getRealName().equals(values.realName()))
                    throw conflict();
            } else if (!owner.equals(person) || fields.containsKey("studentNumber")) {
                throw conflict();
            }
            for (var entry : mapper.byStudent(entries.digest(values.studentNumber()))) {
                if (organization.equals(entry.getOrganizationId()) && !person.equals(entry.getPersonId())) throw conflict();
            }
            result.put(decision.rowNumber(), new WorkbookCorrection(person, fields));
        }
        return result;
    }

    String planFingerprint(long actor, QualificationRows.Import source, List<ParsedRow> parsed, PersonReadContext context) {
        return planFingerprint(actor, source, parsed, context, false);
    }

    String planFingerprint(long actor, QualificationRows.Import source, List<ParsedRow> parsed,
                           PersonReadContext context, boolean full) {
        var dependencies = new ArrayList<Object>();
        if (full) dependencies.add(List.of("FULL_REVIEW",
                businessScopes.membershipVersion(source.getOrganizationId(), context.evaluatedAt())));
        for (var row : parsed) {
            String person = null;
            try {
                if (row.errors().isEmpty()) person = identifiers.rosterPerson(row.values().studentNumber());
            } catch (cn.jualn.miniapp.common.exception.ContractProblemException e) {
                if (e.getStatus() != HttpStatus.CONFLICT) throw e;
            }
            if (person == null) dependencies.add(List.of(row.rowNumber(), row.errors(), "NO_CURRENT_PERSON"));
            else {
                var profile = managed.profile(person);
                var head = facts.head(person);
                dependencies.add(List.of(row.rowNumber(), person, profile.getRevision(), profile.getBindingRevision(),
                        head == null ? 0 : head.getRevision(), facts.memberships(person).toString()));
            }
        }
        for (var input : parsed) {
            dependencies.add(matching.resolution(actor, source, input, context.evaluatedAt()));
            if (input.errors().isEmpty()) dependencies.add(mapper.byStudent(entries.digest(input.values().studentNumber())).stream()
                    .map(e -> List.of(e.getId(), e.getRevision())).toList());
        }
        var org = facts.organization(source.getOrganizationId());
        return secrets.digest("roster-dependency-plan", encode(List.of(actor, source.getId(), source.getRevision(),
                source.getFileFingerprint(), source.getNamespace(), identifiers.rosterNamespace(),
                org.getRevision(), org.getType(), context.authorityVersion(),
                accounts.current(actor, context.evaluatedAt()).authorizationVersion(), dependencies)));
    }

    record MissingMember(String personId, String membershipId, String realName) {}

    List<MissingMember> missingMembers(long actor, QualificationRows.Import source, List<ParsedRow> rows, LocalDateTime at) {
        return missingMembers(actor, source, rows, at, Map.of());
    }

    private List<MissingMember> missingMembers(long actor, QualificationRows.Import source, List<ParsedRow> rows,
                                               LocalDateTime at, Map<Integer, WorkbookCorrection> changes) {
        var matched = new java.util.HashSet<String>();
        for (var input : rows) {
            var correction = changes.get(input.rowNumber());
            if (correction != null) matched.add(correction.person());
            else if ("KEEP".equals(matching.resolution(actor, source, input, at).membershipAction()))
                matched.add(identifiers.rosterPerson(input.values().studentNumber()));
        }
        return businessScopes.registeredRoster(source.getOrganizationId(), at).stream()
                .filter(member -> !matched.contains(member.personId()))
                .map(member -> new MissingMember(member.personId(), member.membershipId(),
                        managed.profile(member.personId()).getRealName()))
                .toList();
    }

    private java.util.Map<String, RosterImportCommand.MissingMemberDecision> reviewDecisions(
            RosterImportCommand.ReviewDecision review, List<MissingMember> reverse) {
        var decisions = new java.util.HashMap<String, RosterImportCommand.MissingMemberDecision>();
        if (review == null) return decisions;
        if (review.decisions() == null || review.decisions().size() > 10000) throw invalid("review.decisions");
        var cycles = reverse.stream().map(MissingMember::membershipId).collect(java.util.stream.Collectors.toSet());
        for (var decision : review.decisions()) {
            if (decision == null || decision.action() == null || !cycles.contains(decision.membershipId())
                    || !Set.of("RETAIN", "REMOVE", "DEFER").contains(decision.action())
                    || decisions.putIfAbsent(decision.membershipId(), decision) != null) throw invalid("review.decisions");
            if ("RETAIN".equals(decision.action()) || decision.basis() != null) text(decision.basis(), 256, "review.basis");
        }
        return decisions;
    }

    void requireEffects(long actor, String organization, List<List<String>> effects, boolean review, LocalDateTime at) {
        if (review) access.requireOperation(actor, organization, "VERIFY_ROSTER", at);
        for (var actions : effects) {
            if (actions.contains("CREATE") || actions.contains("JOIN")) access.requireOperation(actor, organization, "ADD", at);
            if (actions.contains("CORRECT")) access.requireOperation(actor, organization, "MAINTAIN_PROFILE", at);
            if (actions.contains("REMOVE")) access.requireOperation(actor, organization, "REMOVE", at);
        }
    }

    static String reverseAction(String action) {
        return switch (action) { case "RETAIN" -> "UNCHANGED"; case "REMOVE" -> "REMOVE"; default -> "SKIP"; };
    }

    WorkbookSelection selectWorkbook(long actor, QualificationRows.Import batch, List<ParsedRow> parsed,
            String planId, List<Integer> skipRows, RosterImportCommand.ReviewDecision review, PersonReadContext c,
            Map<Integer, WorkbookCorrection> changes) {
        editable(batch, c.evaluatedAt(), true);
        if (!"PREVIEW_READY".equals(batch.getState()) || batch.getRowCount() < 1)
            throw problem(HttpStatus.UNPROCESSABLE_ENTITY, "roster-import-invalid");
        validateDuplicates(parsed);
        boolean full = review != null;
        var skipped = new java.util.HashSet<Integer>();
        var rowNumbers = parsed.stream().map(ParsedRow::rowNumber).collect(java.util.stream.Collectors.toSet());
        if (skipRows == null || skipRows.stream().anyMatch(number -> !rowNumbers.contains(number) || !skipped.add(number)))
            throw invalid("skipRows");
        var selected = parsed.stream().filter(input -> !skipped.contains(input.rowNumber())).toList();
        if ((!full && selected.isEmpty()) || selected.stream().anyMatch(input -> !input.errors().isEmpty()))
            throw problem(HttpStatus.UNPROCESSABLE_ENTITY, "roster-import-invalid");
        if (!planId.equals(batch.getPlanId()) || batch.getPlanExpiresAt() == null || !batch.getPlanExpiresAt().isAfter(c.evaluatedAt())
                || !planFingerprint(actor,batch,parsed,c,full).equals(batch.getPlanFingerprint()))
            throw problem(HttpStatus.CONFLICT, "person-plan-stale");
        if (changes.keySet().stream().anyMatch(skipped::contains)) throw invalid("workbook/corrections");
        var correctedPeople = changes.values().stream().map(WorkbookCorrection::person).collect(java.util.stream.Collectors.toSet());
        for (var input : selected) {
            if (changes.containsKey(input.rowNumber())) continue;
            if ("BLOCKED".equals(matching.resolution(actor, batch, input, c.evaluatedAt()).outcome())) throw conflict();
            var person = identifiers.rosterPerson(input.values().studentNumber());
            if (person != null && correctedPeople.contains(person)) throw conflict();
        }
        var reverse = full ? missingMembers(actor, batch, parsed, c.evaluatedAt(), changes) : List.<MissingMember>of();
        var decisions = reviewDecisions(review, reverse);
        if (reverse.stream().anyMatch(member -> {
            var decision = decisions.get(member.membershipId());
            return decision != null && "REMOVE".equals(decision.action()) && managed.everBound(member.personId(), actor);
        })) throw problem(HttpStatus.FORBIDDEN, "person-self-governance-forbidden");
        return new WorkbookSelection(selected, skipped, reverse, decisions);
    }

    RosterImportResults.ImportEffect importEffect(long actor, QualificationRows.Import batch, ParsedRow row,
                                                       boolean skip, PersonReadContext context, WorkbookCorrection correction) {
        var view = matching.resolution(actor, batch, row, context.evaluatedAt());
        var number = row.values().studentNumber();
        var source = new RosterImportResults.ImportSource(safe(row.values().realName(), 100),
                number == null ? null : number.length() <= 2 ? "****" : mask(number),
                safe(row.values().majorClass(), 200), row.stageId(), row.admissionYear(), row.cohortId(), row.stageEffectiveOn());
        if (correction != null) return new RosterImportResults.ImportEffect(row.rowNumber(), batch.getOrganizationId(),
                List.of("REUSE", "CORRECT"), "DIFFERS", "APPLY", null, source, null, null,
                List.copyOf(correction.fields().keySet()));
        if ("BLOCKED".equals(view.outcome())) {
            return new RosterImportResults.ImportEffect(row.rowNumber(), batch.getOrganizationId(), List.of("SKIP"),
                    "UNRESOLVED", "SKIP", row.errors().isEmpty() ? "UNRESOLVED" : "INVALID_ROW", source);
        }
        boolean created = identifiers.rosterPerson(row.values().studentNumber()) == null;
        boolean added = "ADD".equals(view.membershipAction());
        var outcome = matching.personnelMatch(row, view, null, context, batch.getOrganizationId()).outcome();
        var actions = skip ? List.of("SKIP") : List.of(created ? "CREATE" : "REUSE", added ? "JOIN" : "UNCHANGED");
        return new RosterImportResults.ImportEffect(row.rowNumber(), batch.getOrganizationId(), actions,
                outcome, skip ? "SKIP" : "APPLY", null, source);
    }

    static void editable(QualificationRows.Import row, LocalDateTime at, boolean commit) {
        if (!row.getExpiresAt().isAfter(at))
            throw problem(commit ? HttpStatus.GONE : HttpStatus.CONFLICT, commit ? "roster-import-expired" : "roster-state-conflict");
        if ("COMMITTED".equals(row.getState())) throw conflict();
    }

    static void validateDuplicates(List<ParsedRow> rows) {
        var counts = new HashMap<String, Integer>();
        for (var row : rows) if (row.values().studentNumber() != null)
            counts.merge(row.values().studentNumber().strip(), 1, Integer::sum);
        for (var row : rows) if (row.values().studentNumber() != null && counts.get(row.values().studentNumber().strip()) > 1
                && row.errors().stream().noneMatch(e -> "studentNumber".equals(e.field()) && "DUPLICATE".equals(e.code())))
            row.errors().add(new RowError("studentNumber", "DUPLICATE"));
    }

    static String safe(String s, int max) {
        return s == null || s.isBlank() || s.codePointCount(0, s.length()) > max ? null : s;
    }
}
