package cn.jualn.miniapp.module.person.service.roster;

import cn.jualn.miniapp.module.person.model.roster.RosterImportModels;


import cn.jualn.miniapp.module.person.service.facts.PersonMembershipFacts;
import cn.jualn.miniapp.module.person.service.facts.RosterCompletenessGovernance;
import cn.jualn.miniapp.module.person.service.facts.RosterPersonFacts;

import static cn.jualn.miniapp.module.person.service.support.PersonnelReads.*;

import cn.jualn.miniapp.module.person.service.facts.PersonFactReaders;
import cn.jualn.miniapp.module.person.service.facts.PersonReadContext;
import cn.jualn.miniapp.module.person.service.access.PersonAuthorityGate.Access;
import cn.jualn.miniapp.module.person.service.profile.ManagedPersonService;
import cn.jualn.miniapp.module.person.service.profile.ManagedPersonIdentifierService;
import cn.jualn.miniapp.module.person.service.profile.ManagedPersonAccess;
import cn.jualn.miniapp.module.person.service.support.PersonnelJournal;
import cn.jualn.miniapp.module.person.service.support.PersonPrivateData;

import org.springframework.transaction.annotation.Isolation;
import cn.jualn.miniapp.module.person.model.roster.RosterImportModels.Commit;
import cn.jualn.miniapp.module.person.model.roster.RosterEntryModels.Entry;
import cn.jualn.miniapp.module.person.model.roster.RosterImportModels.Import;
import cn.jualn.miniapp.module.person.model.roster.RosterWorkbookModels.Mapping;
import cn.jualn.miniapp.module.person.model.roster.RosterImportModels.ParsedRow;
import cn.jualn.miniapp.module.person.model.roster.RosterImportModels.PreviewPage;
import cn.jualn.miniapp.module.person.model.roster.RosterImportModels.PreviewRow;
import cn.jualn.miniapp.module.person.model.roster.RosterImportModels.Resolution;
import cn.jualn.miniapp.module.person.model.PersonnelQueryModels.Resource;
import cn.jualn.miniapp.module.person.model.roster.RosterImportModels.RowError;

import cn.jualn.miniapp.module.person.entity.QualificationRows;
import cn.jualn.miniapp.module.person.mapper.ManagedPersonMapper;
import cn.jualn.miniapp.module.person.mapper.PersonMapper;
import cn.jualn.miniapp.module.person.mapper.QualificationMapper;

import cn.jualn.miniapp.module.authorization.service.access.TransactionalAuthorization;
import com.fasterxml.jackson.core.type.TypeReference;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.conflict;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.decode;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.encode;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.etag;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.id;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.instant;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.invalid;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.key;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.mask;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.match;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.one;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.page;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.problem;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.reason;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.text;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.unavailable;

/** Workbook mapping, preview and the complete atomic roster commit workflow. */
@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.REPEATABLE_READ)
public class PartyRosterImports {
    private final PartyPersonnelCorrections corrections;
    private final QualificationMapper mapper;
    private final PersonMapper facts;
    private final PersonFactReaders readers;
    private final PersonMembershipFacts personMembershipFacts;
    private final RosterCompletenessGovernance rosterCompletenessGovernance;
    private final RosterPersonFacts rosterPersonFacts;
    private final TransactionalAuthorization accounts;
    private final RosterAccess access;
    private final PersonPrivateData secrets;
    private final RosterWorkbook excel;
    private final PersonnelJournal journal;
    private final ManagedPersonMapper managed;
    private final ManagedPersonService profiles;
    private final ManagedPersonIdentifierService identifiers;
    private final ManagedPersonAccess personAccess;
    private final cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes businessScopes;
    private final cn.jualn.miniapp.module.person.service.facts.PersonCatalog catalog;
    private final PartyRosterEntries entries;

    public Resource<Import> map(long actor, String id, Mapping command, String key, String match) {
        var c = readers.open(cn.jualn.miniapp.module.person.service.access.PersonAuthorityGate.Access.EXCLUSIVE, actor);
        var row = owned(actor, id, true, c.evaluatedAt());
        var replay = journal.replay(actor, "mapPartyRosterImport", id, key, command, Import.class);
        if (replay != null) {
            if (replay.value().planId() != null) return replay;
            if (!replay.value().version().equals(Long.toString(row.getRevision())))
                throw problem(HttpStatus.PRECONDITION_FAILED, "precondition-failed");
            restoreMissingPlan(actor, row, c);
            return resource(RosterImportSnapshot.project(row, c.evaluatedAt()), row.getRevision(), 200, null);
        }
        match(match, row.getRevision());
        editable(row, c.evaluatedAt(), false);
        Object before = RosterImportSnapshot.currentMapping(row) ? RosterImportSnapshot.project(row, c.evaluatedAt()) : decode(facts.event(row.getLastEventId()).getAfterJson(),com.fasterxml.jackson.databind.JsonNode.class);
        var parsed = excel.parse(workbook(row,c.evaluatedAt()), command, catalog).stream().map(input -> {
            var cohort = input.cohortNumber() == null || input.stageId() == null ? null
                    : facts.cohortByNumber(row.getOrganizationId(), input.stageId(), input.cohortNumber());
            if (cohort == null && input.cohortNumber() != null)
                input.errors().add(new RowError("cohortNumber", "INVALID_CELL"));
            if (input.stageEffectiveOn() != null && (input.stageEffectiveOn().getYear() < 1000
                    || input.stageEffectiveOn().isAfter(PartyPersonnelCorrections.today(c))))
                input.errors().add(new RowError("stageEffectiveOn", "INVALID_CELL"));
            return new ParsedRow(input.rowNumber(), input.values(), input.stageId(), input.errors(),
                    input.admissionYear(), input.cohortNumber(), cohort == null ? null : cohort.cohortId(), input.stageEffectiveOn());
        }).toList();
        validateDuplicates(parsed);
        row.setMappingJson(encode(command));
        row.setPreview(secrets.encrypt("preview", encode(parsed).getBytes(StandardCharsets.UTF_8)));
        row.setState("PREVIEW_READY");
        row.setRevision(row.getRevision() + 1);
        row.setRowCount(parsed.size());
        row.setInvalidRowCount((int) parsed.stream().filter(r -> !r.errors().isEmpty()).count());
        row.setLastEventId(id());
        assignPlan(row, planFingerprint(actor, row, parsed, c), c.evaluatedAt());
        var result = journal.append(actor, "mapPartyRosterImport", id, key, command, row.getLastEventId(), "ROSTER_IMPORT", row.getRevision(), before, RosterImportSnapshot.project(row, c.evaluatedAt()),
                "Map roster source", row.getSourceReference(), "ADMIN_VERIFIED_SOURCE", row.getSourceReference(), row.getRevision(), actor, c.evaluatedAt(), 200, null);
        // last_event_id references the event written by journal.append.
        one(mapper.saveImport(row));
        one(mapper.savePlan(row));
        finish(actor, row, true);
        return result;
    }

    public Resource<PreviewPage> rows(long actor,String id,int page,int size) {
        return rows(actor, id, page, size, "INCREMENTAL");
    }
    public Resource<PreviewPage> rows(long actor,String id,int page,int size,String mode) {
        if (!Set.of("INCREMENTAL", "FULL_REVIEW").contains(mode)) throw invalid("mode");
        boolean full = "FULL_REVIEW".equals(mode);
        page(page,size);var c=readers.open(cn.jualn.miniapp.module.person.service.access.PersonAuthorityGate.Access.EXCLUSIVE,actor);var row=owned(actor,id,false,c.evaluatedAt());
        workbook(row,c.evaluatedAt());
        if(!Set.of("PREVIEW_READY","COMMITTED").contains(row.getState()) || full && "COMMITTED".equals(row.getState()))
            throw conflict();
        if(!"COMMITTED".equals(row.getState()) && !row.getExpiresAt().isAfter(c.evaluatedAt())) throw problem(HttpStatus.GONE,"roster-import-expired");
        var parsed=parsed(row);validateDuplicates(parsed);var mapping=decode(row.getMappingJson(),Mapping.class);
        updatePlan(actor, row, parsed, c, full);
        var reverse = full ? paginate(missingMembers(actor, row, parsed, c.evaluatedAt()).stream()
                .map(member -> new RosterImportModels.MissingMember(member.membershipId(), member.realName())).toList(),
                page, size, c.evaluatedAt()) : null;
        var review = reverse == null ? null : new RosterImportModels.RosterReviewPage(reverse.items(), reverse.totalItems());
        var pageOfInputs = paginate(parsed, page, size, c.evaluatedAt());
        var values=pageOfInputs.items().stream().map(r->{
            var resolved=classify(actor,row,r,c.evaluatedAt());var errors=new ArrayList<>(r.errors());
            if(errors.isEmpty() && "BLOCKED".equals(resolved.view().outcome())) errors.add(new RowError("row","CONFLICT",null,
                "PERSON_AUTHORIZED".equals(resolved.view().visibility())?resolved.reason():null,null));
            return new PreviewRow(r.rowNumber(),safe(r.values().realName(),100),r.values().studentNumber(),
                    safe(r.values().majorClass(),200),r.stageId(),errors,resolved.view(), workbookMatch(actor, row.getOrganizationId(), r, resolved, c),
                    r.admissionYear(), r.cohortNumber(), r.cohortId(), r.stageEffectiveOn());
        }).toList();
        return resource(new PreviewPage(values,page,size,pageOfInputs.totalItems(),instant(c.evaluatedAt()),id,Long.toString(row.getRevision()),mapping.sheetIndex(),mapping.headerRow(),row.getPlanId(),instant(row.getPlanExpiresAt()),review),row.getRevision(),200,null);
    }
    QualificationRows.Import owned(long actor, String id, boolean write, LocalDateTime at) {
        access.capabilities(actor, write, at);
        var row = mapper.rosterImport(id);
        if (row == null || row.getCreator() != actor || !access.organization(actor, row.getOrganizationId(), write, at))
            throw problem(HttpStatus.NOT_FOUND, "not-found");
        if (mapper.importCorruption(id) != 0) throw unavailable();
        if(write) access.requireImport(actor,row.getOrganizationId(),at);
        return row;
    }

    byte[] workbook(QualificationRows.Import row,LocalDateTime at) {
        if(row.getWorkbook()==null || !row.getFileRetainUntil().isAfter(at))
            throw problem(HttpStatus.GONE,"roster-file-unavailable");
        return secrets.decrypt("workbook",row.getWorkbook());
    }

    void restoreMissingPlan(long actor, QualificationRows.Import row, PersonReadContext context) {
        if ("PREVIEW_READY".equals(row.getState()) && row.getExpiresAt().isAfter(context.evaluatedAt())
                && (row.getPlanId() == null || row.getPlanExpiresAt() == null)) {
            updatePlan(actor, row, parsed(row), context);
        }
    }

    private void updatePlan(long actor, QualificationRows.Import row, List<ParsedRow> parsed, PersonReadContext context) {
        updatePlan(actor, row, parsed, context, false);
    }
    private void updatePlan(long actor, QualificationRows.Import row, List<ParsedRow> parsed, PersonReadContext context, boolean full) {
        String fingerprint = planFingerprint(actor, row, parsed, context, full);
        if (row.getPlanId() == null || !fingerprint.equals(row.getPlanFingerprint())
                || row.getPlanExpiresAt() == null || !row.getPlanExpiresAt().isAfter(context.evaluatedAt())) {
            assignPlan(row, fingerprint, context.evaluatedAt());
            one(mapper.savePlan(row));
        }
    }
    private static void assignPlan(QualificationRows.Import row, String fingerprint, LocalDateTime at) {
        row.setPlanId(id());
        row.setPlanFingerprint(fingerprint);
        var expires = at.plusMinutes(10);
        row.setPlanExpiresAt(expires.isBefore(row.getExpiresAt()) ? expires : row.getExpiresAt());
    }
    private String planFingerprint(long actor,QualificationRows.Import source,List<ParsedRow> parsed,PersonReadContext context) {
        return planFingerprint(actor, source, parsed, context, false);
    }
    private String planFingerprint(long actor,QualificationRows.Import source,List<ParsedRow> parsed,PersonReadContext context, boolean full) {
        var dependencies=new ArrayList<Object>();
        if (full) dependencies.add(List.of("FULL_REVIEW", businessScopes.membershipVersion(source.getOrganizationId(), context.evaluatedAt())));
        for(var row:parsed) {
            String person=null;try {if(row.errors().isEmpty()) person=identifiers.rosterPerson(row.values().studentNumber());}
            catch(cn.jualn.miniapp.common.exception.ContractProblemException e) {if(e.getStatus()!=HttpStatus.CONFLICT) throw e;}
            if(person==null) dependencies.add(List.of(row.rowNumber(),row.errors(),"NO_CURRENT_PERSON"));
            else {var profile=managed.profile(person);var head=facts.head(person);
                dependencies.add(List.of(row.rowNumber(),person,profile.getRevision(),profile.getBindingRevision(),head==null?0:head.getRevision(),facts.memberships(person).toString()));}
        }
        for(var input:parsed) {
            dependencies.add(resolution(actor,source,input,context.evaluatedAt()));
            if(input.errors().isEmpty()) dependencies.add(mapper.byStudent(entries.digest(input.values().studentNumber())).stream()
                .map(e->List.of(e.getId(),e.getRevision())).toList());
        }
        var org=facts.organization(source.getOrganizationId());
        return secrets.digest("roster-dependency-plan",encode(List.of(actor,source.getId(),source.getRevision(),source.getFileFingerprint(),source.getNamespace(),identifiers.rosterNamespace(),org.getRevision(),org.getType(),context.authorityVersion(),accounts.current(actor,context.evaluatedAt()).authorizationVersion(),dependencies)));
    }
    private record ClassifiedRow(Resolution view,String reason) {}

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
    private RosterImportModels.PersonnelMatch workbookMatch(long actor, String organization, ParsedRow input,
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

    private Resolution resolution(long actor,QualificationRows.Import source,ParsedRow input,LocalDateTime at) {return classify(actor,source,input,at).view();}
    private ClassifiedRow classify(long actor,QualificationRows.Import source,ParsedRow input,LocalDateTime at) {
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

    private ClassifiedRow classify(long actor, String organization, String namespace, ParsedRow input, String selectedPerson, LocalDateTime at) {
        boolean directory=personAccess.optionalDirectoryRead(actor,at);
        String person=selectedPerson;boolean blocked=!input.errors().isEmpty() || !java.util.Objects.equals(namespace,identifiers.rosterNamespace());String reason=null;
        try {if(!blocked && input.values().studentNumber()!=null) {
            var numbered=identifiers.rosterPerson(input.values().studentNumber());
            if (selectedPerson!=null && !selectedPerson.equals(numbered)) { blocked=true; reason="IDENTIFIER_CONFLICT"; }
            else person=numbered;
        }}
        catch(cn.jualn.miniapp.common.exception.ContractProblemException e) {if(e.getStatus()!=HttpStatus.CONFLICT) throw e;blocked=true;reason="IDENTIFIER_CONFLICT";}
        boolean readable=directory;
        if(person!=null && !readable) readable=personAccess.optionalRead(actor,person,at);
        boolean present=person!=null && facts.memberships(person).stream().anyMatch(m->organization.equals(m.getOrganizationId()) && !m.getValidFrom().isAfter(at) && (m.getValidUntil()==null || m.getValidUntil().isAfter(at)));
        boolean sourceExists=false;
        if(person!=null) {
            if(!input.values().realName().equals(managed.profile(person).getRealName())) {blocked=true;reason="NAME_MISMATCH";}
            if(managed.everBound(person,actor)) blocked=true;
            if(!present && facts.memberships(person).stream().anyMatch(m->organization.equals(m.getOrganizationId()) && m.getValidFrom().isAfter(at))) {blocked=true;reason="LOCAL_MEMBERSHIP_CONFLICT";}
            for(var previous:input.values().studentNumber() == null ? List.<QualificationRows.Entry>of() : mapper.byStudent(entries.digest(input.values().studentNumber()))) {
                if(!organization.equals(previous.getOrganizationId())) continue;
                sourceExists=true;
                entries.values(previous);
                if(!person.equals(previous.getPersonId())) {blocked=true;if(reason==null) reason="SOURCE_CONFLICT";}
            }
        }
        return new ClassifiedRow(new Resolution(readable?"PERSON_AUTHORIZED":"LOCAL_ONLY",blocked?"BLOCKED":"READY",blocked?"BLOCKED":present?"KEEP":"ADD",readable?(blocked?"BLOCKED":person==null?"CREATE":"REUSE"):null,readable?person:null,blocked?"BLOCKED":sourceExists?"KEEP":"CREATE"),reason);
    }
    private record MissingMember(String personId, String membershipId, String realName) {}

    private List<MissingMember> missingMembers(long actor, QualificationRows.Import source, List<ParsedRow> rows, LocalDateTime at) {
        return missingMembers(actor, source, rows, at, Map.of());
    }

    private List<MissingMember> missingMembers(long actor, QualificationRows.Import source, List<ParsedRow> rows,
                                               LocalDateTime at, Map<Integer, WorkbookCorrection> changes) {
        var matched = new java.util.HashSet<String>();
        for (var input : rows) {
            var correction = changes.get(input.rowNumber());
            if (correction != null) matched.add(correction.person());
            else if ("KEEP".equals(resolution(actor, source, input, at).membershipAction()))
                matched.add(identifiers.rosterPerson(input.values().studentNumber()));
        }
        return businessScopes.registeredRoster(source.getOrganizationId(), at).stream()
                .filter(member -> !matched.contains(member.personId()))
                .map(member -> new MissingMember(member.personId(), member.membershipId(),
                        managed.profile(member.personId()).getRealName()))
                .toList();
    }

    private java.util.Map<String, RosterImportModels.MissingMemberDecision> reviewDecisions(
            RosterImportModels.ReviewDecision review, List<MissingMember> reverse) {
        var decisions = new java.util.HashMap<String, RosterImportModels.MissingMemberDecision>();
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

    private void requireExactReviewedSet(String organization, Set<String> expectedPeople,
                                         java.util.Map<String, String> retainedCycles, LocalDateTime at) {
        var current = businessScopes.registeredRoster(organization, at);
        var actual = current.stream().map(member -> member.personId()).collect(java.util.stream.Collectors.toSet());
        if (current.size() != actual.size() || !actual.equals(expectedPeople) || current.stream().anyMatch(member ->
                retainedCycles.containsKey(member.personId()) && !retainedCycles.get(member.personId()).equals(member.membershipId())))
            throw problem(HttpStatus.CONFLICT, "person-plan-stale");
    }

    record WorkbookCorrection(String person, Map<String, String> fields) {}
    record WorkbookPreview(String fingerprint, LocalDateTime expires, String etag,
                           List<PartyPersonnelPlans.Effect> effects, Map<Integer, WorkbookCorrection> corrections) {}

    private record WorkbookSelection(List<ParsedRow> selected, Set<Integer> skipped, List<MissingMember> reverse,
                                     java.util.Map<String, RosterImportModels.MissingMemberDecision> decisions) {}

    private Map<Integer, WorkbookCorrection> workbookCorrections(long actor, String organization, List<ParsedRow> parsed,
            PartyPersonnelPlans.Workbook command, PersonReadContext context) {
        var result = new HashMap<Integer, WorkbookCorrection>();
        if (command.corrections() == null) return result;
        if (command.corrections().size() > parsed.size()) throw invalid("workbook/corrections");
        var inputs = parsed.stream().collect(java.util.stream.Collectors.toMap(ParsedRow::rowNumber, input -> input));
        var people = new java.util.HashSet<String>();
        for (var decision : command.corrections()) {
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

    WorkbookPreview previewWorkbook(long actor, String organization, PartyPersonnelPlans.Workbook command, PersonReadContext context) {
        text(command.importId(), 128, "importId");
        text(command.parsedPlanId(), 128, "parsedPlanId");
        text(command.version(), 128, "version");
        var at = context.evaluatedAt();
        var batch = owned(actor, command.importId(), true, at);
        if (!organization.equals(batch.getOrganizationId())) throw problem(HttpStatus.NOT_FOUND, "not-found");
        if (!Long.toString(batch.getRevision()).equals(command.version())) throw problem(HttpStatus.CONFLICT, "person-plan-stale");
        var parsed = parsed(batch);
        var changes = workbookCorrections(actor, organization, parsed, command, context);
        var selection = selectWorkbook(actor, batch, parsed, command.parsedPlanId(), command.skipRows(), command.review(), context, changes);
        var requiredKeeps = selection.selected().stream().filter(input -> !changes.containsKey(input.rowNumber())).filter(input ->
                "DIFFERS".equals(personnelMatch(input, resolution(actor, batch, input, at), null, context, batch.getOrganizationId()).outcome()))
                .map(ParsedRow::rowNumber).collect(java.util.stream.Collectors.toSet());
        var keep = command.keepCurrentRows() == null ? List.<Integer>of() : command.keepCurrentRows();
        if (keep.size() != requiredKeeps.size() || !requiredKeeps.equals(new java.util.HashSet<>(keep)))
            throw invalid("workbook/keepCurrentRows");
        var effects = new ArrayList<PartyPersonnelPlans.Effect>();
        for (var input : parsed) {
            var correction = changes.get(input.rowNumber());
            var effect = importEffect(actor, batch, input, selection.skipped().contains(input.rowNumber()), context, correction);
            effects.add(new PartyPersonnelPlans.Effect(effect.sequence(), organization, null,
                    safe(input.values().realName(), 100), effect.actions(), effect.correctedFields(),
                    correction == null ? null : correction.fields()));
        }
        int sequence = parsed.stream().mapToInt(ParsedRow::rowNumber).max().orElse(0);
        for (var member : selection.reverse()) {
            var decision = selection.decisions().get(member.membershipId());
            effects.add(new PartyPersonnelPlans.Effect(++sequence, organization, null, member.realName(),
                    List.of(reverseAction(decision == null ? "DEFER" : decision.action()))));
        }
        requireEffects(actor,organization,effects.stream().map(PartyPersonnelPlans.Effect::actions).toList(),command.review()!=null,at);
        var digest = secrets.digest("party-workbook-preview", encode(List.of(batch.getPlanFingerprint(), command, effects)));
        return new WorkbookPreview(digest, batch.getPlanExpiresAt(), etag(batch.getRevision()), effects, changes);
    }

    private void requireEffects(long actor,String organization,List<List<String>> effects,boolean review,LocalDateTime at) {
        if(review) access.requireOperation(actor,organization,"VERIFY_ROSTER",at);
        for(var actions:effects) {
            if(actions.contains("CREATE") || actions.contains("JOIN")) access.requireOperation(actor,organization,"ADD",at);
            if(actions.contains("CORRECT")) access.requireOperation(actor,organization,"MAINTAIN_PROFILE",at);
            if(actions.contains("REMOVE")) access.requireOperation(actor,organization,"REMOVE",at);
        }
    }

    private static String reverseAction(String action) {
        return switch (action) { case "RETAIN" -> "UNCHANGED"; case "REMOVE" -> "REMOVE"; default -> "SKIP"; };
    }

    private WorkbookSelection selectWorkbook(long actor, QualificationRows.Import batch, List<ParsedRow> parsed,
            String planId, List<Integer> skipRows, RosterImportModels.ReviewDecision review, PersonReadContext c,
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
            if ("BLOCKED".equals(resolution(actor, batch, input, c.evaluatedAt()).outcome())) throw conflict();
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

    public Resource<Import> commit(long actor, String id, Commit command, String key, String match) {
        if (command != null && command.review() != null) throw invalid("review");
        var context = readers.open(cn.jualn.miniapp.module.person.service.access.PersonAuthorityGate.Access.EXCLUSIVE, actor);
        return commitInContext(actor, id, command, key, match, context, Map.of());
    }

    Resource<Import> commitInContext(long actor, String id, Commit command, String key, String match, PersonReadContext c,
                                     Map<Integer, WorkbookCorrection> changes) {
        if (command == null || !Boolean.TRUE.equals(command.confirmSource())) throw invalid("confirmSource");
        text(command.planId(),128,"planId");
        reason(command.reason(), command.verificationReference());
        c.requireUser(actor);
        var row = owned(actor, id, true, c.evaluatedAt());
        var replay = journal.replay(actor, "commitPartyRosterImport", id, key, command, Import.class);
        if (replay != null) return replay;
        match(match, row.getRevision());
        var parsed = parsed(row);
        var selection = selectWorkbook(actor, row, parsed, command.planId(), command.skipRows(), command.review(), c, changes);
        boolean full = command.review() != null;
        var skipped = selection.skipped();
        var selected = selection.selected();
        var reverse = selection.reverse();
        var decisions = selection.decisions();
        boolean complete = full && skipped.isEmpty() && reverse.stream().allMatch(member -> {
            var decision = decisions.get(member.membershipId());
            return decision != null && !"DEFER".equals(decision.action());
        });
        var expected = new java.util.HashSet<String>();
        var appliedCycles = new java.util.HashMap<String, String>();
        var retained = new java.util.HashMap<String, String>();
        var rosterBefore = complete ? rosterCompletenessGovernance.rosterBeforeReview(actor, row.getOrganizationId(), c.evaluatedAt())
                : rosterCompletenessGovernance.partyRosterBefore(row.getOrganizationId(), c.evaluatedAt());
        boolean unresolved = parsed.stream().filter(input -> skipped.contains(input.rowNumber()))
                .filter(input -> input.errors().isEmpty() || input.errors().stream().anyMatch(error -> "DUPLICATE".equals(error.code())))
                .anyMatch(input -> "BLOCKED".equals(resolution(actor, row, input, c.evaluatedAt()).outcome()));
        var effects = new ArrayList<>(parsed.stream().map(input -> importEffect(actor, row, input,
                skipped.contains(input.rowNumber()), c, changes.get(input.rowNumber()))).toList());
        requireEffects(actor,row.getOrganizationId(),effects.stream().map(RosterImportModels.ImportEffect::actions).toList(),full,c.evaluatedAt());
        for(var decision:decisions.values()) if("REMOVE".equals(decision.action())) access.requireOperation(actor,row.getOrganizationId(),"REMOVE",c.evaluatedAt());
        if (complete) for (var member : businessScopes.registeredRoster(row.getOrganizationId(), c.evaluatedAt()))
            retained.put(member.personId(), member.membershipId());
        var before=RosterImportSnapshot.project(row,c.evaluatedAt());
        for(var input:selected) {
            String source=row.getId()+":"+input.rowNumber();String childKey=secrets.digest("roster-child-command",key+":"+input.rowNumber());
            var correction = changes.get(input.rowNumber());
            String person;
            if (correction == null) {
                person = register(actor, row.getOrganizationId(), input, null, source, row.getRevision(), childKey, c);
            } else {
                person = correction.person();
                corrections.apply(actor, row.getOrganizationId(), person, correction.fields(), command.reason(),
                        command.verificationReference(), childKey, c);
            }
            expected.add(person);
            appliedCycles.put(person, currentRegisteredCycle(row.getOrganizationId(), person, c.evaluatedAt()));
            var existing=mapper.byStudent(entries.digest(input.values().studentNumber())).stream()
                .filter(e->row.getOrganizationId().equals(e.getOrganizationId())).findFirst().orElse(null);
            if(existing!=null) {
                continue;
            }
            var entry = new QualificationRows.Entry();
            entry.setId(id());
            entry.setImportId(id);
            entry.setOrganizationId(row.getOrganizationId());
            entry.setPersonId(person);
            entry.setPrivateValues(entries.encrypt("entry", input.values()));
            entry.setStudentDigest(entries.digest(input.values().studentNumber()));
            entry.setExpectedStageId(input.stageId());
            entry.setBaselineStatus("ACTIVE");
            entry.setRevision(1);
            entry.setSourceReference(row.getSourceReference());
            entry.setSourceApprover(actor);
            entry.setLastEventId(id());
            journal.append(actor, "IMPORT_ENTRY", entry.getId(), key, row.getFileFingerprint(), entry.getLastEventId(), "ROSTER_ENTRY", 1, null, entries.project(entry, c.evaluatedAt()),
                    command.reason(), command.verificationReference(), "ADMIN_VERIFIED_SOURCE", entry.getSourceReference(), row.getRevision(), actor, c.evaluatedAt(), 200, null);
            one(mapper.insertEntry(entry));
        }
        int sequence = parsed.stream().mapToInt(ParsedRow::rowNumber).max().orElse(0);
        for (var member : reverse) {
            var decision = decisions.get(member.membershipId());
            String action = decision == null ? "DEFER" : decision.action();
            if ("REMOVE".equals(action)) {
                personMembershipFacts.removeReviewedMember(actor, row.getOrganizationId(), member.personId(), member.membershipId(),
                        command.reason(), command.verificationReference(),
                        secrets.digest("roster-review-remove", row.getId() + ":" + member.membershipId()), c);
            } else if ("RETAIN".equals(action)) expected.add(member.personId());
            effects.add(new RosterImportModels.ImportEffect(++sequence, row.getOrganizationId(),
                    List.of(reverseAction(action)),
                    "ALREADY_MEMBER", action, null, new RosterImportModels.ImportSource(member.realName(), null, null, null, null, null, null),
                    member.membershipId(), decision == null ? null : decision.basis()));
        }
        if (complete) requireExactReviewedSet(row.getOrganizationId(), expected, retained, c.evaluatedAt());
        row.setFileRetainUntil(c.evaluatedAt().plusHours(24));
        row.setState("COMMITTED");
        row.setApprovedBy(actor);
        row.setImportedCount(selected.size());
        row.setRevision(row.getRevision() + 1);
        row.setLastEventId(id());
        var totals = new RosterImportModels.ImportTotals(count(effects, "CREATE"), count(effects, "REUSE"), count(effects, "CORRECT"),
                count(effects, "JOIN"), count(effects, "REMOVE"), count(effects, "UNCHANGED"), count(effects, "SKIP"));
        journal.append(actor, "recordPartyPersonnelImportResults", id, key, command, id(), "ROSTER_TRACE", 1,
                null, new RosterImportModels.ImportResults(effects, 1, effects.size(), effects.size(), totals,
                        full ? complete ? "COMPLETE" : "NEEDS_REVIEW" : null),
                command.reason(), command.verificationReference(), "ADMIN_VERIFIED_SOURCE",
                row.getSourceReference(), row.getRevision(), actor, c.evaluatedAt(), 200, null);
        var result = journal.append(actor, "commitPartyRosterImport", id, key, command, row.getLastEventId(), "ROSTER_IMPORT", row.getRevision(), before, RosterImportSnapshot.project(row, c.evaluatedAt()),
                command.reason(), command.verificationReference(), "ADMIN_VERIFIED_SOURCE", row.getSourceReference(), row.getRevision(), actor, c.evaluatedAt(), 200, null);
        one(mapper.saveImport(row));
        if (complete) rosterCompletenessGovernance.confirmReviewedRoster(actor, rosterBefore, row.getLastEventId(),
                command.reason(), command.verificationReference(), c.evaluatedAt());
        else rosterCompletenessGovernance.finishPartyRoster(actor, rosterBefore, row.getLastEventId(), unresolved || full, c.evaluatedAt());
        one(facts.advanceEpoch(Long.parseLong(c.authorityVersion())));
        finish(actor,row,true);
        ManagedPersonService.recheckBeforeCommit(() -> {
            requireEffects(actor,row.getOrganizationId(),effects.stream().map(RosterImportModels.ImportEffect::actions).toList(),full,facts.now());
            var at = facts.now();
            for (var member : appliedCycles.entrySet()) {
                if (!member.getValue().equals(currentRegisteredCycle(row.getOrganizationId(), member.getKey(), at)))
                    throw problem(HttpStatus.CONFLICT, "person-plan-stale");
            }
        });
        return result;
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

    String register(long actor, String organization, ParsedRow input, String selectedPerson,
                    String source, long sourceVersion, String childKey, PersonReadContext context) {
        var number = input.values().studentNumber();
        String person = registrationPerson(number, selectedPerson);
        boolean created = person == null;
        if (created) {
            person = profiles.createFromRoster(actor, input.values().realName(), input.values().majorClass(),
                    source, childKey, context).personId();
            if (number != null) identifiers.registerFromRoster(actor, person, number, source, childKey, context);
        }
        if (managed.everBound(person, actor)) throw problem(HttpStatus.FORBIDDEN, "person-self-governance-forbidden");
        rosterPersonFacts.initializeRosterPerson(actor, person, organization, input.stageId(), source, sourceVersion, actor,
                childKey, created, context);
        if (created) corrections.supplement(actor, organization, person, input.admissionYear(),
                input.admissionYear() != null, input.cohortId(), input.cohortId() != null,
                input.stageEffectiveOn(), context, null);
        return person;
    }

    private RosterImportModels.ImportEffect importEffect(long actor, QualificationRows.Import batch, ParsedRow row,
                                                       boolean skip, PersonReadContext context, WorkbookCorrection correction) {
        var view = resolution(actor, batch, row, context.evaluatedAt());
        var number = row.values().studentNumber();
        var source = new RosterImportModels.ImportSource(safe(row.values().realName(), 100),
                number == null ? null : number.length() <= 2 ? "****" : mask(number),
                safe(row.values().majorClass(), 200), row.stageId(), row.admissionYear(), row.cohortId(), row.stageEffectiveOn());
        if (correction != null) return new RosterImportModels.ImportEffect(row.rowNumber(), batch.getOrganizationId(),
                List.of("REUSE", "CORRECT"), "DIFFERS", "APPLY", null, source, null, null,
                List.copyOf(correction.fields().keySet()));
        if ("BLOCKED".equals(view.outcome())) {
            return new RosterImportModels.ImportEffect(row.rowNumber(), batch.getOrganizationId(), List.of("SKIP"),
                    "UNRESOLVED", "SKIP", row.errors().isEmpty() ? "UNRESOLVED" : "INVALID_ROW", source);
        }
        boolean created = identifiers.rosterPerson(row.values().studentNumber()) == null;
        boolean added = "ADD".equals(view.membershipAction());
        var outcome = personnelMatch(row, view, null, context, batch.getOrganizationId()).outcome();
        var actions = skip ? List.of("SKIP") : List.of(created ? "CREATE" : "REUSE", added ? "JOIN" : "UNCHANGED");
        return new RosterImportModels.ImportEffect(row.rowNumber(), batch.getOrganizationId(), actions,
                outcome, skip ? "SKIP" : "APPLY", null, source);
    }

    private static int count(List<RosterImportModels.ImportEffect> effects, String action) {
        return Math.toIntExact(effects.stream().filter(effect -> effect.actions().contains(action)).count());
    }

    private void finish(long actor, QualificationRows.Import row, boolean write) {
        org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(new org.springframework.transaction.support.TransactionSynchronization() {
            @Override
            public void beforeCommit(boolean readOnly) {
                access.requireOrganization(actor, row.getOrganizationId(), write, facts.now());
                access.active(row.getOrganizationId());
                if (!row.getExpiresAt().isAfter(facts.now()))
                    throw "COMMITTED".equals(row.getState()) ? problem(HttpStatus.GONE, "roster-import-expired") : conflict();
            }
        });
    }

    private static void editable(QualificationRows.Import row, LocalDateTime at, boolean commit) {
        if (!row.getExpiresAt().isAfter(at))
            throw problem(commit ? HttpStatus.GONE : HttpStatus.CONFLICT, commit ? "roster-import-expired" : "roster-state-conflict");
        if ("COMMITTED".equals(row.getState())) throw conflict();
    }

    private List<ParsedRow> parsed(QualificationRows.Import row) {
        if(!RosterImportSnapshot.currentMapping(row)) throw conflict();
        return decode(new String(secrets.decrypt("preview", row.getPreview()), StandardCharsets.UTF_8), new TypeReference<List<ParsedRow>>() {
        });
    }

    private void validateDuplicates(List<ParsedRow> rows) {
        var counts=new HashMap<String,Integer>();
        for(var row:rows) if(row.values().studentNumber()!=null) counts.merge(row.values().studentNumber().strip(),1,Integer::sum);
        for(var row:rows) if(row.values().studentNumber()!=null && counts.get(row.values().studentNumber().strip())>1
            && row.errors().stream().noneMatch(e->"studentNumber".equals(e.field()) && "DUPLICATE".equals(e.code()))) row.errors().add(new RowError("studentNumber","DUPLICATE"));
    }

    private static String safe(String s, int max) {
        return s == null || s.isBlank() || s.codePointCount(0, s.length()) > max ? null : s;
    }
}
