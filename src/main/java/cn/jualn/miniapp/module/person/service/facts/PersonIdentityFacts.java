package cn.jualn.miniapp.module.person.service.facts;

import cn.jualn.miniapp.module.person.model.PersonFactHistory;
import cn.jualn.miniapp.module.person.model.PersonFactPage;
import cn.jualn.miniapp.module.person.model.PersonIdentity;
import cn.jualn.miniapp.module.person.model.PersonIdentity.ChangeKind;
import cn.jualn.miniapp.module.person.model.PersonIdentity.IdentityChange;
import cn.jualn.miniapp.module.person.model.PersonScopeGrant.Action;
import cn.jualn.miniapp.module.person.model.PersonScopeGrant.Domain;
import cn.jualn.miniapp.module.person.model.PersonnelQueryModels.Resource;
import cn.jualn.miniapp.common.time.PlatformTime;
import static cn.jualn.miniapp.module.person.service.facts.FactCommandEvidence.future;
import static cn.jualn.miniapp.module.person.service.facts.FactCommandEvidence.reason;
import static cn.jualn.miniapp.module.person.service.facts.PersonFactJournal.key;
import static cn.jualn.miniapp.module.person.service.facts.PersonFactJournal.one;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.id;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.page;

import cn.jualn.miniapp.module.person.service.profile.ManagedPersonService;
import org.springframework.transaction.annotation.Isolation;
import cn.jualn.miniapp.module.person.entity.PersonRows;
import cn.jualn.miniapp.module.person.mapper.PersonMapper;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

import java.util.Objects;
import java.util.Set;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static cn.jualn.miniapp.module.person.PersonProblems.conflict;
import static cn.jualn.miniapp.module.person.PersonProblems.invalid;
import static cn.jualn.miniapp.module.person.PersonProblems.problem;

/** PersonIdentity evidence and explicit identity/experience changes. */
@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.REPEATABLE_READ)
public class PersonIdentityFacts {
    private final PersonMapper mapper;
    private final PersonFactReaders readers;
    private final PersonCatalog catalog;
    private final PersonFactJournal journal;
    private final PersonFactAccess access;
    private final PersonFactHeads heads;

    public PersonCatalog.Catalog stages(long actor) {
        var c = readers.open(actor);
        access.capability(actor, Domain.IDENTITY, false, c.evaluatedAt());
        return catalog.value();
    }

    public Resource<PersonIdentity> identity(long actor, String person) {
        var c = readers.open(actor);
        access.capability(actor, Domain.IDENTITY, false, c.evaluatedAt());
        access.person(actor, person, Domain.IDENTITY, Action.READ, c, c.evaluatedAt());
        return journal.result(PersonProjection.identity(person, heads.head(person)), 200, null);
    }

    public PersonFactPage<PersonFactHistory<PersonIdentity>> identityHistory(long actor, String person, int page, int size) {
        page(page, size);
        var c = readers.open(actor);
        access.capability(actor, Domain.IDENTITY, false, c.evaluatedAt());
        access.person(actor, person, Domain.IDENTITY, Action.READ, c, c.evaluatedAt());
        return new PersonFactPage<>(mapper.history(person, true, size, (long) (page - 1) * size).stream().map(e -> journal.history(e, PersonIdentity.class)).toList(), page, size, mapper.historyCount(person, true));
    }

    public Resource<PersonIdentity> changeIdentity(long actor, String person, IdentityChange command, String key, String match) {
        validate(command);
        key(key);
        var c = readers.open(cn.jualn.miniapp.module.person.service.access.PersonAuthorityGate.Access.EXCLUSIVE, actor);
        var now = c.evaluatedAt();
        access.capability(actor, Domain.IDENTITY, true, now);
        access.requireNotSelf(actor, person);
        access.person(actor, person, Domain.IDENTITY, Action.MAINTAIN, c, now);
        String op = "changePersonIdentity", target = person;
        var prior = journal.receipt(actor, op, target, key, command, PersonIdentity.class);
        if (prior != null) return prior;
        journal.etag(match, PersonProjection.identity(person, heads.head(person)));
        var result = writeIdentity(actor, person, command, key, now, null);
        one(mapper.advanceEpoch(Long.parseLong(c.authorityVersion())));
        access.capability(actor, Domain.IDENTITY, true, mapper.now());
        now = mapper.now();
        access.person(actor, person, Domain.IDENTITY, Action.MAINTAIN, c, now);
        future(command.validUntil(), now);
        var completedCommand = command;
        ManagedPersonService.recheckBeforeCommit(() -> {
            var at = mapper.now();
            access.capability(actor, Domain.IDENTITY, true, at);
            access.person(actor, person, Domain.IDENTITY, Action.MAINTAIN, c, at);
            future(completedCommand.validUntil(), at);
        });
        return result;
    }

    /** An untouched identity head is not the same as verified NONE or an explicit UNKNOWN decision. */
    public boolean initialStageUnrecorded(String person, PersonReadContext context) {
        context.requirePerson(person);
        return initialStageUnrecorded(person, heads.head(person));
    }

    private boolean initialStageUnrecorded(String person, PersonRows.Head h) {
        return h != null && "UNKNOWN".equals(h.getIdentityVerification()) && h.getIdentityChangeId() == null
                && h.getIdentityPresence() == null && h.getCurrentRecordId() == null && h.getStageId() == null
                && h.getIdentityStatus() == null && h.getIdentityValidFrom() == null && h.getIdentityValidUntil() == null
                && h.getIdentityVerifiedBy() == null && h.getIdentityVerifiedAt() == null
                && mapper.experiences(person).isEmpty();
    }

    public void correctStageFromPartyPlan(long actor, String person, String stage, String reason, String reference,
                                          String key, PersonReadContext context, java.time.LocalDate effective) {
        context.requireUser(actor);
        var h = heads.head(person);
        boolean initial = initialStageUnrecorded(person, h);
        if (!initial && (h == null || !"VERIFIED".equals(h.getIdentityVerification()))) throw conflict();
        boolean absent = initial || "NONE".equals(h.getIdentityPresence());
        var command = new IdentityChange(absent ? ChangeKind.RECORD : ChangeKind.CORRECT, stage,
                h.getIdentityValidUntil(), absent ? null : h.getLastChangeId(), reason, reference);
        writeIdentity(actor, person, command, key, context.evaluatedAt(), effective);
        ManagedPersonService.recheckBeforeCommit(() -> future(command.validUntil(), mapper.now()));
    }

    private Resource<PersonIdentity> writeIdentity(long actor, String person, IdentityChange command, String key, LocalDateTime now, java.time.LocalDate effective) {
        String op = "changePersonIdentity", target = person;
        var h = heads.head(person);
        var before = PersonProjection.identity(person, h);
        var active = before.currentRecord() != null && "ACTIVE".equals(before.currentRecord().status())
                && (before.currentRecord().validUntil() == null || before.currentRecord().validUntil().isAfter(now));
        if (Set.of(ChangeKind.RECORD, ChangeKind.TRANSITION, ChangeKind.CORRECT).contains(command.kind())) {
            if (!catalog.confirmed(command.stageId())) throw problem(HttpStatus.CONFLICT, "person-stage-unconfirmed");
            if (command.kind() == ChangeKind.RECORD && active || command.kind() == ChangeKind.TRANSITION && (!active || Objects.equals(command.stageId(), before.currentRecord().stageId())))
                throw conflict();
            if (command.kind() == ChangeKind.CORRECT && (h == null || !Objects.equals(command.correctsChangeId(), h.getLastChangeId())))
                throw conflict();
            future(command.validUntil(), now);
        }
        if (Set.of(ChangeKind.INVALIDATE, ChangeKind.REVOKE).contains(command.kind()) && !active) throw conflict();
        if (command.kind() == ChangeKind.VERIFY_NONE && active) throw conflict();
        h = heads.mutable(person, h);
        String event = id();
        h.setRevision(Math.addExact(h.getRevision(), 1));
        h.setLastChangeId(event);
        h.setIdentityChangeId(event);
        switch (command.kind()) {
            case RECORD, TRANSITION, CORRECT -> {
                clearIdentity(h);
                h.setIdentityVerification("VERIFIED");
                h.setIdentityPresence("RECORDED");
                h.setCurrentRecordId(event);
                h.setStageId(command.stageId());
                h.setIdentityStatus("ACTIVE");
                h.setIdentityValidFrom(now);
                h.setIdentityValidUntil(command.validUntil());
            }
            case INVALIDATE, REVOKE ->
                    h.setIdentityStatus(command.kind() == ChangeKind.REVOKE ? "REVOKED" : "INACTIVE");
            case VERIFY_NONE -> {
                clearIdentity(h);
                h.setIdentityVerification("VERIFIED");
                h.setIdentityPresence("NONE");
            }
            case MARK_UNKNOWN, MARK_DISPUTED -> {
                clearIdentity(h);
                h.setIdentityVerification(command.kind() == ChangeKind.MARK_UNKNOWN ? "UNKNOWN" : "DISPUTED");
            }
        }
        if ("VERIFIED".equals(h.getIdentityVerification())) {
            h.setIdentityVerifiedBy(actor);
            h.setIdentityVerifiedAt(now);
        }
        var after = PersonProjection.identity(person, h);
        var result = journal.result(after, 200, null);
        journal.persist(actor, op, target, key, command, event, "PERSON", h.getRevision(), command.kind().name(), before, after, command.reason(), command.verificationReference(), "LOCAL_MANUAL", command.correctsChangeId(), result, now);
        heads.saveHead(h);
        var today = PlatformTime.fromUtc(now).toLocalDate();
        var history = mapper.experiences(person);
        var previous = history.isEmpty() ? null : history.get(0);
        boolean open = previous != null && previous.endedBefore() == null;
        boolean recording = "ACTIVE".equals(h.getIdentityStatus());
        if (open && recording && active && previous.stageId().equals(h.getStageId())) return result;
        var boundary = effective == null ? today : effective;
        if (boundary.isAfter(today)) throw conflict();
        if (open) {
            if (previous.effectiveOn() != null && !boundary.isAfter(previous.effectiveOn())) throw conflict();
            one(mapper.closeExperience(previous.id(), boundary));
        } else if (previous != null && boundary.isBefore(previous.endedBefore())) throw conflict();
        if (recording) {
            one(mapper.openExperience(new PersonMapper.Experience(event, person, h.getStageId(), null,
                    effective != null || open || command.kind() == ChangeKind.TRANSITION ? boundary : null, null)));
        }
        return result;
    }

    private static void clearIdentity(PersonRows.Head h) {
        h.setIdentityPresence(null);
        h.setCurrentRecordId(null);
        h.setStageId(null);
        h.setIdentityStatus(null);
        h.setIdentityValidFrom(null);
        h.setIdentityValidUntil(null);
        h.setIdentityVerifiedBy(null);
        h.setIdentityVerifiedAt(null);
    }

    public static void validate(IdentityChange c) {
        if (c == null || c.kind() == null) throw invalid("kind");
        reason(c.reason(), c.verificationReference());
        boolean stage = Set.of(ChangeKind.RECORD, ChangeKind.TRANSITION, ChangeKind.CORRECT).contains(c.kind());
        if (stage && c.stageId() == null || !stage && (c.stageId() != null || c.validUntil() != null) || (c.kind() == ChangeKind.CORRECT) != (c.correctsChangeId() != null))
            throw invalid("kind");
    }

}
