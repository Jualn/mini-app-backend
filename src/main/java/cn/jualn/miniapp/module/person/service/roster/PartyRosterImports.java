package cn.jualn.miniapp.module.person.service.roster;

import cn.jualn.miniapp.module.person.entity.QualificationRows;
import cn.jualn.miniapp.module.person.mapper.ManagedPersonMapper;
import cn.jualn.miniapp.module.person.mapper.PersonMapper;
import cn.jualn.miniapp.module.person.mapper.QualificationMapper;
import cn.jualn.miniapp.module.person.model.PersonnelQueryModels.Resource;
import cn.jualn.miniapp.module.person.model.roster.PartyPersonnelEffect;
import cn.jualn.miniapp.module.person.model.roster.PersonnelWorkbook;
import cn.jualn.miniapp.module.person.model.roster.RosterImportBatch;
import cn.jualn.miniapp.module.person.model.roster.RosterImportCommand;
import cn.jualn.miniapp.module.person.model.roster.RosterImportModels.ParsedRow;
import cn.jualn.miniapp.module.person.model.roster.RosterImportModels.PreviewPage;
import cn.jualn.miniapp.module.person.model.roster.RosterImportModels.PreviewRow;
import cn.jualn.miniapp.module.person.model.roster.RosterImportModels.RowError;
import cn.jualn.miniapp.module.person.model.roster.RosterImportModels;
import cn.jualn.miniapp.module.person.model.roster.RosterImportResults;
import cn.jualn.miniapp.module.person.model.roster.RosterWorkbookModels.Mapping;
import cn.jualn.miniapp.module.person.service.access.PersonAuthorityGate.Access;
import cn.jualn.miniapp.module.person.service.facts.PersonFactReaders;
import cn.jualn.miniapp.module.person.service.facts.PersonMembershipFacts;
import cn.jualn.miniapp.module.person.service.facts.PersonReadContext;
import cn.jualn.miniapp.module.person.service.facts.RosterCompletenessGovernance;
import cn.jualn.miniapp.module.person.service.facts.RosterPersonFacts;
import cn.jualn.miniapp.module.person.service.profile.ManagedPersonIdentifierService;
import cn.jualn.miniapp.module.person.service.profile.ManagedPersonService;
import cn.jualn.miniapp.module.person.service.roster.RosterWorkbookPlan.WorkbookCorrection;
import cn.jualn.miniapp.module.person.service.support.PersonPrivateData;
import cn.jualn.miniapp.module.person.service.support.PersonnelJournal;
import com.fasterxml.jackson.core.type.TypeReference;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import static cn.jualn.miniapp.module.person.service.roster.RosterWorkbookPlan.editable;
import static cn.jualn.miniapp.module.person.service.roster.RosterWorkbookPlan.reverseAction;
import static cn.jualn.miniapp.module.person.service.roster.RosterWorkbookPlan.safe;
import static cn.jualn.miniapp.module.person.service.roster.RosterWorkbookPlan.validateDuplicates;
import static cn.jualn.miniapp.module.person.service.support.PersonnelReads.paginate;
import static cn.jualn.miniapp.module.person.service.support.PersonnelReads.resource;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.conflict;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.decode;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.encode;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.etag;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.id;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.instant;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.invalid;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.key;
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
    private final RosterAccess access;
    private final PersonPrivateData secrets;
    private final RosterWorkbook excel;
    private final PersonnelJournal journal;
    private final ManagedPersonMapper managed;
    private final ManagedPersonService profiles;
    private final ManagedPersonIdentifierService identifiers;
    private final PartyPersonnelMatching matching;
    private final RosterWorkbookPlan planning;
    private final cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes businessScopes;
    private final cn.jualn.miniapp.module.person.service.facts.PersonCatalog catalog;
    private final PartyRosterEntries entries;

    public Resource<RosterImportBatch> map(long actor, String id, Mapping command, String key, String match) {
        var c = readers.open(Access.EXCLUSIVE, actor);
        var row = owned(actor, id, true, c.evaluatedAt());
        var replay = journal.replay(actor, "mapPartyRosterImport", id, key, command, RosterImportBatch.class);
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
        assignPlan(row, planning.planFingerprint(actor, row, parsed, c), c.evaluatedAt());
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
        page(page,size);var c=readers.open(Access.EXCLUSIVE,actor);var row=owned(actor,id,false,c.evaluatedAt());
        workbook(row,c.evaluatedAt());
        if(!Set.of("PREVIEW_READY","COMMITTED").contains(row.getState()) || full && "COMMITTED".equals(row.getState()))
            throw conflict();
        if(!"COMMITTED".equals(row.getState()) && !row.getExpiresAt().isAfter(c.evaluatedAt())) throw problem(HttpStatus.GONE,"roster-import-expired");
        var parsed=parsed(row);validateDuplicates(parsed);var mapping=decode(row.getMappingJson(),Mapping.class);
        updatePlan(actor, row, parsed, c, full);
        var reverse = full ? paginate(planning.missingMembers(actor, row, parsed, c.evaluatedAt()).stream()
                .map(member -> new RosterImportModels.MissingMember(member.membershipId(), member.realName())).toList(),
                page, size, c.evaluatedAt()) : null;
        var review = reverse == null ? null : new RosterImportModels.RosterReviewPage(reverse.items(), reverse.totalItems());
        var pageOfInputs = paginate(parsed, page, size, c.evaluatedAt());
        var values=pageOfInputs.items().stream().map(r->{
            var resolved=matching.classify(actor,row,r,c.evaluatedAt());var errors=new ArrayList<>(r.errors());
            if(errors.isEmpty() && "BLOCKED".equals(resolved.view().outcome())) errors.add(new RowError("row","CONFLICT",null,
                "PERSON_AUTHORIZED".equals(resolved.view().visibility())?resolved.reason():null,null));
            return new PreviewRow(r.rowNumber(),safe(r.values().realName(),100),r.values().studentNumber(),
                    safe(r.values().majorClass(),200),r.stageId(),errors,resolved.view(), matching.workbookMatch(actor, row.getOrganizationId(), r, resolved, c),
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
        String fingerprint = planning.planFingerprint(actor, row, parsed, context, full);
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
    private void requireExactReviewedSet(String organization, Set<String> expectedPeople,
                                         java.util.Map<String, String> retainedCycles, LocalDateTime at) {
        var current = businessScopes.registeredRoster(organization, at);
        var actual = current.stream().map(member -> member.personId()).collect(java.util.stream.Collectors.toSet());
        if (current.size() != actual.size() || !actual.equals(expectedPeople) || current.stream().anyMatch(member ->
                retainedCycles.containsKey(member.personId()) && !retainedCycles.get(member.personId()).equals(member.membershipId())))
            throw problem(HttpStatus.CONFLICT, "person-plan-stale");
    }

    record WorkbookPreview(String fingerprint, LocalDateTime expires, String etag,
                           List<PartyPersonnelEffect> effects, Map<Integer, WorkbookCorrection> corrections) {}

    WorkbookPreview previewWorkbook(long actor, String organization, PersonnelWorkbook command, PersonReadContext context) {
        text(command.importId(), 128, "importId");
        text(command.parsedPlanId(), 128, "parsedPlanId");
        text(command.version(), 128, "version");
        var at = context.evaluatedAt();
        var batch = owned(actor, command.importId(), true, at);
        if (!organization.equals(batch.getOrganizationId())) throw problem(HttpStatus.NOT_FOUND, "not-found");
        if (!Long.toString(batch.getRevision()).equals(command.version())) throw problem(HttpStatus.CONFLICT, "person-plan-stale");
        var parsed = parsed(batch);
        var changes = planning.workbookCorrections(actor, organization, parsed, command.corrections(), context);
        var selection = planning.selectWorkbook(actor, batch, parsed, command.parsedPlanId(), command.skipRows(), command.review(), context, changes);
        var requiredKeeps = selection.selected().stream().filter(input -> !changes.containsKey(input.rowNumber())).filter(input ->
                "DIFFERS".equals(matching.personnelMatch(input, matching.resolution(actor, batch, input, at), null, context, batch.getOrganizationId()).outcome()))
                .map(ParsedRow::rowNumber).collect(java.util.stream.Collectors.toSet());
        var keep = command.keepCurrentRows() == null ? List.<Integer>of() : command.keepCurrentRows();
        if (keep.size() != requiredKeeps.size() || !requiredKeeps.equals(new java.util.HashSet<>(keep)))
            throw invalid("workbook/keepCurrentRows");
        var effects = new ArrayList<PartyPersonnelEffect>();
        for (var input : parsed) {
            var correction = changes.get(input.rowNumber());
            var effect = planning.importEffect(actor, batch, input, selection.skipped().contains(input.rowNumber()), context, correction);
            effects.add(new PartyPersonnelEffect(effect.sequence(), organization, null,
                    safe(input.values().realName(), 100), effect.actions(), effect.correctedFields(),
                    correction == null ? null : correction.fields()));
        }
        int sequence = parsed.stream().mapToInt(ParsedRow::rowNumber).max().orElse(0);
        for (var member : selection.reverse()) {
            var decision = selection.decisions().get(member.membershipId());
            effects.add(new PartyPersonnelEffect(++sequence, organization, null, member.realName(),
                    List.of(reverseAction(decision == null ? "DEFER" : decision.action()))));
        }
        planning.requireEffects(actor,organization,effects.stream().map(PartyPersonnelEffect::actions).toList(),command.review()!=null,at);
        var digest = secrets.digest("party-workbook-preview", encode(List.of(batch.getPlanFingerprint(), command, effects)));
        return new WorkbookPreview(digest, batch.getPlanExpiresAt(), etag(batch.getRevision()), effects, changes);
    }

    public Resource<RosterImportBatch> commit(long actor, String id, RosterImportCommand command, String key, String match) {
        if (command != null && command.review() != null) throw invalid("review");
        var context = readers.open(Access.EXCLUSIVE, actor);
        return commitInContext(actor, id, command, key, match, context, Map.of());
    }

    Resource<RosterImportBatch> commitInContext(long actor, String id, RosterImportCommand command, String key, String match, PersonReadContext c,
                                     Map<Integer, WorkbookCorrection> changes) {
        if (command == null || !Boolean.TRUE.equals(command.confirmSource())) throw invalid("confirmSource");
        text(command.planId(),128,"planId");
        reason(command.reason(), command.verificationReference());
        c.requireUser(actor);
        var row = owned(actor, id, true, c.evaluatedAt());
        var replay = journal.replay(actor, "commitPartyRosterImport", id, key, command, RosterImportBatch.class);
        if (replay != null) return replay;
        match(match, row.getRevision());
        var parsed = parsed(row);
        var selection = planning.selectWorkbook(actor, row, parsed, command.planId(), command.skipRows(), command.review(), c, changes);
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
                .anyMatch(input -> "BLOCKED".equals(matching.resolution(actor, row, input, c.evaluatedAt()).outcome()));
        var effects = new ArrayList<>(parsed.stream().map(input -> planning.importEffect(actor, row, input,
                skipped.contains(input.rowNumber()), c, changes.get(input.rowNumber()))).toList());
        planning.requireEffects(actor,row.getOrganizationId(),effects.stream().map(RosterImportResults.ImportEffect::actions).toList(),full,c.evaluatedAt());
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
            appliedCycles.put(person, matching.currentRegisteredCycle(row.getOrganizationId(), person, c.evaluatedAt()));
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
            effects.add(new RosterImportResults.ImportEffect(++sequence, row.getOrganizationId(),
                    List.of(reverseAction(action)),
                    "ALREADY_MEMBER", action, null, new RosterImportResults.ImportSource(member.realName(), null, null, null, null, null, null),
                    member.membershipId(), decision == null ? null : decision.basis()));
        }
        if (complete) requireExactReviewedSet(row.getOrganizationId(), expected, retained, c.evaluatedAt());
        row.setFileRetainUntil(c.evaluatedAt().plusHours(24));
        row.setState("COMMITTED");
        row.setApprovedBy(actor);
        row.setImportedCount(selected.size());
        row.setRevision(row.getRevision() + 1);
        row.setLastEventId(id());
        var totals = new RosterImportResults.ImportTotals(count(effects, "CREATE"), count(effects, "REUSE"), count(effects, "CORRECT"),
                count(effects, "JOIN"), count(effects, "REMOVE"), count(effects, "UNCHANGED"), count(effects, "SKIP"));
        journal.append(actor, "recordPartyPersonnelImportResults", id, key, command, id(), "ROSTER_TRACE", 1,
                null, new RosterImportResults(effects, 1, effects.size(), effects.size(), totals,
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
            planning.requireEffects(actor,row.getOrganizationId(),effects.stream().map(RosterImportResults.ImportEffect::actions).toList(),full,facts.now());
            var at = facts.now();
            for (var member : appliedCycles.entrySet()) {
                if (!member.getValue().equals(matching.currentRegisteredCycle(row.getOrganizationId(), member.getKey(), at)))
                    throw problem(HttpStatus.CONFLICT, "person-plan-stale");
            }
        });
        return result;
    }

    String register(long actor, String organization, ParsedRow input, String selectedPerson,
                    String source, long sourceVersion, String childKey, PersonReadContext context) {
        var number = input.values().studentNumber();
        String person = matching.registrationPerson(number, selectedPerson);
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

    private static int count(List<RosterImportResults.ImportEffect> effects, String action) {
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

    private List<ParsedRow> parsed(QualificationRows.Import row) {
        if(!RosterImportSnapshot.currentMapping(row)) throw conflict();
        return decode(new String(secrets.decrypt("preview", row.getPreview()), StandardCharsets.UTF_8), new TypeReference<List<ParsedRow>>() {
        });
    }

}
