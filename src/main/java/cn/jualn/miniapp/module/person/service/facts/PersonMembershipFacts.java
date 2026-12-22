package cn.jualn.miniapp.module.person.service.facts;

import cn.jualn.miniapp.module.person.model.LocalMembership;
import cn.jualn.miniapp.module.person.model.LocalMembership.LocalHistory;
import cn.jualn.miniapp.module.person.model.LocalMembership.LocalMemberChange;
import cn.jualn.miniapp.module.person.model.LocalMembership.LocalMemberKind;
import cn.jualn.miniapp.module.person.model.LocalMembership.OrganizationMemberPage;
import cn.jualn.miniapp.module.person.model.PersonFactHistory;
import cn.jualn.miniapp.module.person.model.PersonFactPage;
import cn.jualn.miniapp.module.person.model.PersonMemberships;
import cn.jualn.miniapp.module.person.model.PersonMemberships.Member;
import cn.jualn.miniapp.module.person.model.PersonMemberships.MemberInput;
import cn.jualn.miniapp.module.person.model.PersonMemberships.MembershipChange;
import cn.jualn.miniapp.module.person.model.PersonScopeGrant.Action;
import cn.jualn.miniapp.module.person.model.PersonScopeGrant.Domain;
import cn.jualn.miniapp.module.person.model.PersonnelQueryModels.Resource;
import cn.jualn.miniapp.module.person.model.Verification;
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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static cn.jualn.miniapp.module.person.PersonProblems.conflict;
import static cn.jualn.miniapp.module.person.PersonProblems.invalid;
import static cn.jualn.miniapp.module.person.PersonProblems.missing;
import static cn.jualn.miniapp.module.person.PersonProblems.problem;
import static cn.jualn.miniapp.module.person.PersonProblems.unavailable;

/** Local and complete membership evidence share the same write and version order. */
@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.REPEATABLE_READ)
public class PersonMembershipFacts {
    private final PersonMapper mapper;
    private final cn.jualn.miniapp.module.person.mapper.ManagedPersonMapper managed;
    private final PersonFactReaders readers;
    private final PersonFactJournal journal;
    private final PersonOrganizations organizationFacts;
    private final cn.jualn.miniapp.module.person.service.roster.RosterAccess rosterAccess;
    private final PersonFactAccess access;
    private final PersonFactHeads heads;
    private final RosterCompletenessGovernance completeness;

    public Resource<PersonMemberships> memberships(long actor, String person) {
        var c = readers.open(actor);
        access.capability(actor, Domain.ORGANIZATION, false, c.evaluatedAt());
        access.person(actor, person, Domain.ORGANIZATION, Action.READ, c, c.evaluatedAt());
        return journal.result(PersonProjection.memberships(person, heads.head(person), mapper.memberships(person), c.evaluatedAt()), 200, null);
    }

    public OrganizationMemberPage organizationMembers(long actor, String organization, int page, int size) {
        page(page, size);
        var c = readers.open(actor);
        access.localAccess(actor, organization, false, c.evaluatedAt());
        if (!"ACTIVE".equals(organizationFacts.org(organization).getStatus())) throw unavailable();
        var q = new PersonMapper.OrganizationMembers(organization, c.evaluatedAt(), size, (long) (page - 1) * size);
        try {
            if (mapper.corruptOrganizationMembers(q) != 0) throw unavailable();
            var total = mapper.organizationMemberCount(q);
            return new OrganizationMemberPage(organization, "REGISTERED_CURRENT_MEMBERS", mapper.organizationMembers(q), page, size, total, c.evaluatedAt());
        } catch (org.springframework.dao.DataAccessException failure) {
            throw unavailable();
        }
    }

    public Resource<LocalMembership> localMembership(long actor, String person, String organization) {
        var c = readers.open(actor);
        access.localAccess(actor, organization, false, c.evaluatedAt());
        return journal.result(localProjection(person, organization, heads.head(person), mapper.memberships(person), c.evaluatedAt()), 200, null);
    }

    public PersonFactPage<LocalHistory> localMembershipHistory(long actor, String person, String organization, int page, int size) {
        page(page, size);
        var c = readers.open(actor);
        access.localAccess(actor, organization, false, c.evaluatedAt());
        var items = mapper.localHistory(person, organization, size, (long) (page - 1) * size).stream().map(e ->
                new LocalHistory(e.getId(), person, organization, journal.decode(e.getLocalAfterJson(), PersonFactJournal.LocalAudit.class).kind(),
                        journal.decode(e.getLocalBeforeJson(), LocalMembership.class), journal.decode(e.getLocalAfterJson(), PersonFactJournal.LocalAudit.class).fact(),
                        Long.toString(e.getOperatorUserId()), e.getRecordedAt(), e.getReason(), e.getVerificationReference(), e.getSource())).toList();
        return new PersonFactPage<>(items, page, size, mapper.localHistoryCount(person, organization));
    }

    public Resource<LocalMembership> changeLocalMembership(long actor, String person, String organization, LocalMemberChange command, String key, String match) {
        if (command == null || command.kind() == null) throw invalid("kind");
        reason(command.reason(), command.verificationReference());
        key(key);
        var c = readers.open(cn.jualn.miniapp.module.person.service.access.PersonAuthorityGate.Access.EXCLUSIVE, actor);
        var now = c.evaluatedAt();
        access.requireNotSelf(actor, person);
        access.localAccess(actor, organization, true, now);
        boolean partyTarget = rosterAccess != null && rosterAccess.canManage(actor, organization, now);
        boolean partyJoin = partyTarget && command.kind() == LocalMemberKind.JOIN
                && hasVisiblePartyMembership(actor, person, organization, now);
        boolean generalWrite = !partyJoin && !(partyTarget && command.kind() == LocalMemberKind.REMOVE);
        if (generalWrite) access.requireGeneralLocalAccess(actor, organization, true, now);
        var organizationRow = organizationFacts.org(organization);
        if (!"ACTIVE".equals(organizationRow.getStatus()))
            throw problem(HttpStatus.CONFLICT, "person-organization-inactive");
        String target = person + ":" + organization, op = "changeOrganizationMemberFact";
        var prior = journal.receipt(actor, op, target, key, command, LocalMembership.class);
        if (prior != null) return prior;
        var h = heads.head(person);
        var rows = new ArrayList<>(mapper.memberships(person));
        var before = localProjection(person, organization, h, rows, now);
        journal.etag(match, before);
        final var evaluatedAt = now;
        var member = rows.stream().filter(m -> organization.equals(m.getOrganizationId()) && !m.getValidFrom().isAfter(evaluatedAt)
                && (m.getValidUntil() == null || m.getValidUntil().isAfter(evaluatedAt))).findFirst().orElse(null);
        if ((command.kind() == LocalMemberKind.JOIN || command.kind() == LocalMemberKind.VERIFY_ABSENT) && member != null
                || (command.kind() == LocalMemberKind.REMOVE || command.kind() == LocalMemberKind.VERIFY_PRESENT) && member == null)
            throw conflict();
        boolean partyChange = partyTarget && (command.kind() == LocalMemberKind.JOIN || command.kind() == LocalMemberKind.REMOVE);
        if (partyChange && command.kind() == LocalMemberKind.JOIN && rows.stream()
                .anyMatch(row -> organization.equals(row.getOrganizationId()) && row.getValidFrom().isAfter(evaluatedAt)))
            throw conflict();
        var rosterBefore = partyChange ? completeness.partyRosterBefore(organization, now) : null;
        var result = writeLocalMembership(actor, person, organization, command, key, now, h, rows, before, member);
        var event = mapper.localMembership(person, organization).getLastEventId();
        completeness.finishPartyRoster(actor, rosterBefore, event, false, now);
        one(mapper.advanceEpoch(Long.parseLong(c.authorityVersion())));
        now = mapper.now();
        access.localAccess(actor, organization, true, now);
        if (member != null && member.getValidUntil() != null && !member.getValidUntil().isAfter(now)) throw conflict();
        var finalMember = command.kind() == LocalMemberKind.REMOVE ? null : member;
        ManagedPersonService.recheckBeforeCommit(() -> {
            var at = mapper.now();
            if (generalWrite) access.requireGeneralLocalAccess(actor, organization, true, at);
            else if (!rosterAccess.canManage(actor, organization, at)
                    || partyJoin && !hasVisiblePartyMembership(actor, person, organization, at)) throw missing();
            access.requireNotSelf(actor, person);
            if (finalMember != null && finalMember.getValidUntil() != null && !finalMember.getValidUntil().isAfter(at))
                throw conflict();
        });
        return result;
    }

    public void removeReviewedMember(long actor, String organization, String person, String membership,
                                     String reason, String reference, String key, PersonReadContext context) {
        var at = context.evaluatedAt();
        rosterAccess.requireOperation(actor,organization,"REMOVE",at);
        access.requireNotSelf(actor, person);
        var h = heads.head(person);
        var rows = new ArrayList<>(mapper.memberships(person));
        var before = localProjection(person, organization, h, rows, at);
        if (before.verification() != Verification.VERIFIED || !membership.equals(before.membershipId()))
            throw problem(HttpStatus.CONFLICT, "person-plan-stale");
        var member = rows.stream().filter(row -> membership.equals(row.getId())).findFirst()
                .orElseThrow(() -> problem(HttpStatus.CONFLICT, "person-plan-stale"));
        var command = new LocalMemberChange(LocalMemberKind.REMOVE, reason, reference);
        writeLocalMembership(actor, person, organization, command, key, at, h, rows, before, member);
        ManagedPersonService.recheckBeforeCommit(() -> access.requireNotSelf(actor, person));
    }

    private Resource<LocalMembership> writeLocalMembership(long actor, String person, String organization,
                                                         LocalMemberChange command, String key, LocalDateTime now,
                                                         PersonRows.Head h, ArrayList<PersonRows.Membership> rows,
                                                         LocalMembership before, PersonRows.Membership member) {
        String target = person + ":" + organization;
        String op = "changeOrganizationMemberFact";
        h = heads.mutable(person, h);
        h.setRevision(Math.addExact(h.getRevision(), 1));
        String event = id();
        h.setLastChangeId(event);
        h.setMembershipChangeId(event);
        // The complete-set verification state is preserved, including UNKNOWN/DISPUTED.
        var fullBefore = membershipEvidence(person, heads.head(person), rows);
        var ended = new ArrayList<PersonRows.Membership>();
        if (command.kind() == LocalMemberKind.JOIN) {
            for (var old : rows) if (organization.equals(old.getOrganizationId())) ended.add(old);
            rows.removeAll(ended);
            member = new PersonRows.Membership();
            member.setId(id());
            member.setPersonId(person);
            member.setOrganizationId(organization);
            member.setValidFrom(now);
            member.setCreatedEventId(event);
            rows.add(member);
        } else if (command.kind() == LocalMemberKind.REMOVE) {
            ended.add(member);
            rows.remove(member);
            member = null;
        } else if (command.kind() == LocalMemberKind.VERIFY_ABSENT) {
            for (var old : rows) if (organization.equals(old.getOrganizationId())) ended.add(old);
            rows.removeAll(ended);
        }
        boolean present = command.kind() == LocalMemberKind.JOIN || command.kind() == LocalMemberKind.VERIFY_PRESENT;
        var after = new LocalMembership(person, organization, Verification.VERIFIED, present ? "PRESENT" : "ABSENT",
                present ? member.getId() : null, present ? member.getValidFrom() : null, Long.toString(h.getRevision()), Long.toString(actor), now);
        var result = journal.result(after, 200, null);
        journal.persist(actor, op, target, key, command, event, "PERSON", h.getRevision(), "LOCAL_MEMBERSHIP_CHANGE", fullBefore, membershipEvidence(person, h, rows), command.reason(), command.verificationReference(), "LOCAL_MANUAL", null, result, now, before);
        for (var old : ended) one(mapper.endMembership(old.getId(), event));
        if (command.kind() == LocalMemberKind.JOIN) one(mapper.insertMembership(member));
        var local = new PersonRows.LocalMembership();
        local.setPersonId(person);
        local.setOrganizationId(organization);
        local.setPresence(after.presence());
        local.setMembershipId(after.membershipId());
        local.setVerifiedBy(actor);
        local.setVerifiedAt(now);
        local.setLastEventId(event);
        int changed = mapper.saveLocalMembership(local);
        if (changed != 1 && changed != 2) throw unavailable();
        heads.saveHead(h);
        return result;
    }

    private boolean hasVisiblePartyMembership(long actor, String person, String target, LocalDateTime at) {
        var profile = managed.profile(person);
        if (profile == null || !"ACTIVE".equals(profile.getStatus())) return false;
        return mapper.memberships(person).stream().anyMatch(member ->
                !target.equals(member.getOrganizationId()) && !member.getValidFrom().isAfter(at)
                        && (member.getValidUntil() == null || member.getValidUntil().isAfter(at))
                        && rosterAccess.canManage(actor, member.getOrganizationId(), at));
    }

    LocalMembership localProjection(String person, String organization, PersonRows.Head h, List<PersonRows.Membership> rows, LocalDateTime now) {
        return PersonProjection.localMembership(person, organization, h, mapper.localMembership(person, organization), rows, now);
    }

    PersonMemberships membershipEvidence(String person, PersonRows.Head h, List<PersonRows.Membership> rows) {
        return new PersonMemberships(person, h == null ? Verification.UNKNOWN : Verification.valueOf(h.getMembershipVerification()),
                rows.stream().sorted(Comparator.comparing(PersonRows.Membership::getOrganizationId)).map(m -> new Member(m.getId(), m.getOrganizationId(), m.getValidFrom(), m.getValidUntil())).toList(),
                h == null ? "0" : Long.toString(h.getRevision()), h == null ? null : h.getLastChangeId(), h == null || h.getMembershipVerifiedBy() == null ? null : Long.toString(h.getMembershipVerifiedBy()), h == null ? null : h.getMembershipVerifiedAt(),
                null, null);
    }

    public PersonFactPage<PersonFactHistory<PersonMemberships>> membershipHistory(long actor, String person, int page, int size) {
        page(page, size);
        var c = readers.open(actor);
        access.capability(actor, Domain.ORGANIZATION, false, c.evaluatedAt());
        access.person(actor, person, Domain.ORGANIZATION, Action.READ, c, c.evaluatedAt());
        return new PersonFactPage<>(mapper.history(person, false, size, (long) (page - 1) * size).stream().map(e -> journal.history(e, PersonMemberships.class)).toList(), page, size, mapper.historyCount(person, false));
    }

    public Resource<PersonMemberships> replaceMemberships(long actor, String person, MembershipChange command, String key, String match) {
        validate(command);
        key(key);
        var c = readers.open(cn.jualn.miniapp.module.person.service.access.PersonAuthorityGate.Access.EXCLUSIVE, actor);
        var now = c.evaluatedAt();
        access.capability(actor, Domain.ORGANIZATION, true, now);
        access.requireNotSelf(actor, person);
        access.person(actor, person, Domain.ORGANIZATION, Action.MAINTAIN, c, now);
        var old = mapper.memberships(person);
        var union = new TreeSet<String>();
        old.forEach(m -> union.add(m.getOrganizationId()));
        if (command.memberships() != null) command.memberships().forEach(m -> union.add(m.organizationId()));
        requireMemberUnion(actor, person, union, now);
        String op = "replacePersonMemberships", target = person;
        var prior = journal.receipt(actor, op, target, key, command, PersonMemberships.class);
        if (prior != null) return prior;
        var h = heads.head(person);
        var before = PersonProjection.memberships(person, h, old, now);
        journal.etag(match, before);
        var desired = command.memberships() == null ? List.<MemberInput>of() : command.memberships();
        var states = mapper.organizationFacts(desired.stream().map(MemberInput::organizationId).toList());
        var byOrganization = new java.util.HashMap<String, MemberInput>();
        for (var m : desired) {
            byOrganization.put(m.organizationId(), m);
            var org = states.get(m.organizationId());
            if (org == null) throw missing();
            if (!"ACTIVE".equals(org.status())) throw problem(HttpStatus.CONFLICT, "person-organization-inactive");
            future(m.validUntil(), now);
        }
        h = heads.mutable(person, h);
        h.setRevision(Math.addExact(h.getRevision(), 1));
        String event = id();
        h.setLastChangeId(event);
        h.setMembershipChangeId(event);
        h.setMembershipVerification(command.verification().name());
        h.setMembershipVerifiedBy(command.verification() == Verification.VERIFIED ? actor : null);
        h.setMembershipVerifiedAt(command.verification() == Verification.VERIFIED ? now : null);
        var keep = new ArrayList<PersonRows.Membership>();
        var ended = new ArrayList<PersonRows.Membership>();
        var added = new ArrayList<PersonRows.Membership>();
        for (var previous : old) {
            var requested = byOrganization.get(previous.getOrganizationId());
            if (requested != null && Objects.equals(requested.validUntil(), previous.getValidUntil()) && (previous.getValidUntil() == null || previous.getValidUntil().isAfter(now)))
                keep.add(previous);
            else ended.add(previous);
        }
        var retained = keep.stream().map(PersonRows.Membership::getOrganizationId).collect(java.util.stream.Collectors.toSet());
        for (var m : desired)
            if (!retained.contains(m.organizationId())) {
                var row = new PersonRows.Membership();
                row.setId(id());
                row.setPersonId(person);
                row.setOrganizationId(m.organizationId());
                row.setValidFrom(now);
                row.setValidUntil(m.validUntil());
                row.setCreatedEventId(event);
                added.add(row);
            }
        var all = new ArrayList<>(keep);
        all.addAll(added);
        var after = PersonProjection.memberships(person, h, all, now);
        var result = journal.result(after, 200, null);
        journal.persist(actor, op, target, key, command, event, "PERSON", h.getRevision(), "REPLACE_MEMBERSHIPS", before, after, command.reason(), command.verificationReference(), "LOCAL_MANUAL", null, result, now);
        mapper.clearLocalMemberships(person);
        for (var row : ended) one(mapper.endMembership(row.getId(), event));
        for (var row : added) one(mapper.insertMembership(row));
        heads.saveHead(h);
        one(mapper.advanceEpoch(Long.parseLong(c.authorityVersion())));
        access.capability(actor, Domain.ORGANIZATION, true, mapper.now());
        now = mapper.now();
        requireMemberUnion(actor, person, union, now);
        for (var m : desired) future(m.validUntil(), now);
        ManagedPersonService.recheckBeforeCommit(() -> {
            var at = mapper.now();
            access.capability(actor, Domain.ORGANIZATION, true, at);
            requireMemberUnion(actor, person, union, at);
            for (var m : desired) future(m.validUntil(), at);
        });
        return result;
    }

    private boolean direct(long actor, String person, Domain domain, Action action, LocalDateTime now) {
        return scopes(actor).stream().anyMatch(s -> "OPERATE".equals(s.getMode()) && domain.name().equals(s.getDomain()) && PersonFactReaders.actions(s).contains(action) && "PERSON".equals(s.getTargetType()) && person.equals(s.getTargetId()) && access.effective(s, now));
    }

    private void requireMemberUnion(long actor, String person, Set<String> organizations, LocalDateTime now) {
        if (readers.rootOwner(actor, now)) return;
        if (direct(actor, person, Domain.ORGANIZATION, Action.MAINTAIN, now)) return;
        if (organizations.isEmpty()) throw missing();
        if (scopes(actor).stream().noneMatch(s -> "OPERATE".equals(s.getMode()) && "ORGANIZATION".equals(s.getDomain())
                && "ORGANIZATION".equals(s.getTargetType()) && PersonFactReaders.actions(s).contains(Action.MAINTAIN) && access.effective(s, now)
                && organizations.stream().allMatch(id -> id.equals(s.getTargetId())))) throw missing();
    }

    private List<PersonRows.Scope> scopes(long actor) {
        if (mapper.corruptScopes(actor) != 0) throw unavailable();
        return mapper.actorScopes(actor);
    }

    public static void validate(MembershipChange c) {
        if (c == null || c.verification() == null) throw invalid("verification");
        reason(c.reason(), c.verificationReference());
        if ((c.verification() == Verification.VERIFIED) != (c.memberships() != null)) throw invalid("memberships");
        if (c.memberships() != null && (c.memberships().size() > 100 || c.memberships().stream().map(MemberInput::organizationId).distinct().count() != c.memberships().size()))
            throw invalid("memberships");
    }

}
