package cn.jualn.miniapp.module.person.service.facts;

import cn.jualn.miniapp.module.person.model.PersonFactPage;
import cn.jualn.miniapp.module.person.model.PersonnelQueryModels.Resource;
import cn.jualn.miniapp.module.person.model.roster.RosterCompleteness;
import cn.jualn.miniapp.module.person.model.roster.RosterCompleteness.RosterChange;
import cn.jualn.miniapp.module.person.model.roster.RosterCompleteness.RosterEvent;
import static cn.jualn.miniapp.module.person.service.facts.FactCommandEvidence.reason;
import static cn.jualn.miniapp.module.person.service.facts.FactCommandEvidence.text;
import static cn.jualn.miniapp.module.person.service.facts.PersonFactJournal.hash;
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


import java.util.Set;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static cn.jualn.miniapp.module.person.PersonProblems.conflict;
import static cn.jualn.miniapp.module.person.PersonProblems.invalid;
import static cn.jualn.miniapp.module.person.PersonProblems.problem;
import static cn.jualn.miniapp.module.person.PersonProblems.unavailable;

/** Completeness proof lifecycle, independent of individual member storage. */
@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.REPEATABLE_READ)
public class RosterCompletenessGovernance {
    private final PersonMapper mapper;
    private final cn.jualn.miniapp.module.person.mapper.PersonBusinessMapper business;
    private final cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes businessScopes;
    private final PersonFactReaders readers;
    private final PersonFactJournal journal;
    private final PersonOrganizations organizationFacts;
    private final PersonFactAccess access;

    public Resource<RosterCompleteness> rosterCompleteness(long actor, String organization) {
        var c = readers.open(cn.jualn.miniapp.module.person.service.access.PersonAuthorityGate.Access.EXCLUSIVE, actor);
        access.localAccess(actor, organization, false, c.evaluatedAt());
        var value = currentRoster(actor, organization, c.evaluatedAt());
        return rosterResult(value);
    }

    public Resource<RosterCompleteness> changeRosterCompleteness(long actor, String organization, RosterChange command, String key, String match) {
        if (command == null || !Set.of("CONFIRM", "REVOKE").contains(command.action() == null ? "" : command.action()))
            throw invalid("action");
        text(command.membershipVersion(), 128, "membershipVersion", false);
        reason(command.reason(), command.verificationReference());
        key(key);
        var c = readers.open(cn.jualn.miniapp.module.person.service.access.PersonAuthorityGate.Access.EXCLUSIVE, actor);
        var now = c.evaluatedAt();
        access.localAccess(actor, organization, true, now);
        String op = "changeOrganizationRosterCompleteness";
        var prior = journal.receipt(actor, op, organization, key, command, RosterCompleteness.class);
        if (prior != null) return prior;
        var before = currentRoster(actor, organization, now);
        if (match == null) throw cn.jualn.miniapp.common.exception.ContractProblemException.preconditionRequired();
        if (!match.matches("\"[^\"\\r\\n]+\"")) throw invalid("If-Match");
        if (!rosterResult(before).etag().equals(match))
            throw cn.jualn.miniapp.common.exception.ContractProblemException.preconditionFailed();
        if (!before.membershipVersion().equals(command.membershipVersion()))
            throw problem(HttpStatus.CONFLICT, "person-plan-stale");
        var row = business.completeness(organization);
        if ("CONFIRM".equals(command.action())) {
            if (!"ACTIVE".equals(organizationFacts.org(organization).getStatus())) throw conflict();
            if (row == null) {
                row = new PersonRows.RosterCompleteness();
                row.setOrganizationId(organization);
            }
            row.setStatus("COMPLETE");
            row.setConfirmedMembershipVersion(before.membershipVersion());
            row.setConfirmedAt(now);
            row.setConfirmedBy(actor);
            row.setSourceReference(command.verificationReference());
        } else {
            if (row == null || row.getConfirmedAt() == null || "REVOKED".equals(row.getStatus())) throw conflict();
            row.setStatus("REVOKED");
        }
        row.setRevision(row.getRevision() + 1);
        row.setLastChangeId(id());
        var after = rosterView(row, organization, before.membershipVersion(), now);
        var result = rosterResult(after);
        journal.persist(actor, op, organization, key, command, row.getLastChangeId(), "ROSTER_COMPLETE", row.getRevision(), command.action(), before, after,
                command.reason(), command.verificationReference(), "LOCAL_MANUAL", null, result, now);
        saveCompleteness(row);
        one(mapper.advanceEpoch(Long.parseLong(c.authorityVersion())));
        final String expected = after.membershipVersion();
        cn.jualn.miniapp.module.person.service.profile.ManagedPersonService.recheckBeforeCommit(() -> {
            var at = mapper.now();
            access.localAccess(actor, organization, true, at);
            if (!expected.equals(businessScopes.membershipVersion(organization, at)))
                throw problem(HttpStatus.CONFLICT, "person-plan-stale");
        });
        return result;
    }

    public PersonFactPage<RosterEvent> rosterCompletenessHistory(long actor, String organization, int page, int size) {
        page(page, size);
        var c = readers.open(cn.jualn.miniapp.module.person.service.access.PersonAuthorityGate.Access.EXCLUSIVE, actor);
        access.localAccess(actor, organization, false, c.evaluatedAt());
        currentRoster(actor, organization, c.evaluatedAt());
        var items = business.rosterHistory(organization, size, (long) (page - 1) * size).stream().map(e -> {
            var value = journal.decode(e.getAfterJson(), RosterCompleteness.class);
            return new RosterEvent(e.getId(), organization, e.getOperation(), e.getRecordedAt().toInstant(ZoneOffset.UTC), value.membershipVersion(),
                    "INVALIDATE".equals(e.getOperation()) ? null : Long.toString(e.getOperatorUserId()), e.getReason(), "INVALIDATE".equals(e.getOperation()) ? null : e.getVerificationReference());
        }).toList();
        return new PersonFactPage<>(items, page, size, business.rosterHistoryCount(organization));
    }

    private RosterCompleteness currentRoster(long actor, String organization, LocalDateTime at) {
        var row = business.completeness(organization);
        businessScopes.requireCompletenessEvidence(row);
        String version = businessScopes.membershipVersion(organization, at);
        if (row != null && "COMPLETE".equals(row.getStatus()) && (!"ACTIVE".equals(organizationFacts.org(organization).getStatus()) || !version.equals(row.getConfirmedMembershipVersion()))) {
            var before = rosterView(row, organization, version, at);
            row.setStatus("INVALIDATED");
            row.setRevision(row.getRevision() + 1);
            row.setLastChangeId(id());
            var after = rosterView(row, organization, version, at);
            journal.persist(actor, "invalidateOrganizationRosterCompleteness", organization, id(), version, row.getLastChangeId(), "ROSTER_COMPLETE", row.getRevision(), "INVALIDATE", before, after,
                    "Membership lifecycle or organization availability changed", "Automatic lifecycle invalidation", "LOCAL_MANUAL", null, rosterResult(after), at);
            saveCompleteness(row);
        }
        if (row != null && row.getRevision() > 0) {
            var event = mapper.event(row.getLastChangeId());
            if (event == null || !organization.equals(event.getAggregateId()) || event.getAggregateVersion() != row.getRevision())
                throw unavailable();
        }
        return rosterView(row, organization, version, at);
    }

    private RosterCompleteness rosterView(PersonRows.RosterCompleteness row, String organization, String membership, LocalDateTime at) {
        String status = row == null ? "UNCONFIRMED" : row.getStatus();
        String version = hash(organization + ":" + status + ":" + (row == null ? 0 : row.getRevision()) + ":" + membership);
        return new RosterCompleteness(organization, status, "COMPLETE".equals(status) ? "VERIFIED" : "UNKNOWN", membership, version, at.toInstant(ZoneOffset.UTC),
                row == null ? null : row.getConfirmedMembershipVersion(), row == null || row.getConfirmedBy() == null ? null : Long.toString(row.getConfirmedBy()),
                row == null || row.getConfirmedAt() == null ? null : row.getConfirmedAt().toInstant(ZoneOffset.UTC), row == null || row.getConfirmedAt() == null ? null : row.getSourceReference(), row == null ? null : row.getLastChangeId());
    }

    private void saveCompleteness(PersonRows.RosterCompleteness row) {
        int changed = business.saveCompleteness(row);
        if (changed != 1 && changed != 2) throw unavailable();
    }

    private Resource<RosterCompleteness> rosterResult(RosterCompleteness value) {
        return new Resource<>(value, "\"" + value.version() + "\"", null, 200);
    }

    public RosterCompleteness partyRosterBefore(String organization, LocalDateTime at) {
        var row = business.completeness(organization);
        if (row == null || !"COMPLETE".equals(row.getStatus()) || !businessScopes.hasCompletenessEvidence(row))
            return null;
        var version = businessScopes.membershipVersion(organization, at);
        return version.equals(row.getConfirmedMembershipVersion()) ? rosterView(row, organization, version, at) : null;
    }

    public void finishPartyRoster(long actor, RosterCompleteness before, String changeId,
                                  boolean unresolved, LocalDateTime at) {
        if (before == null || !"COMPLETE".equals(before.status())) return;
        var organization = before.organizationId();
        var row = business.completeness(organization);
        businessScopes.requireCompletenessEvidence(row);
        if (row == null || !before.version().equals(rosterView(row, organization, before.membershipVersion(), at).version()))
            throw problem(HttpStatus.CONFLICT, "person-plan-stale");
        var version = businessScopes.membershipVersion(organization, at);
        if (!unresolved && version.equals(before.membershipVersion())) return;

        var action = unresolved ? "INVALIDATE" : "ADVANCE";
        if (unresolved) row.setStatus("INVALIDATED");
        else row.setConfirmedMembershipVersion(version);
        row.setRevision(row.getRevision() + 1);
        row.setLastChangeId(id());
        var after = rosterView(row, organization, version, at);
        journal.persist(actor, "recordPartyRosterMembershipChange", organization, changeId, version,
                row.getLastChangeId(), "ROSTER_COMPLETE", row.getRevision(), action, before, after,
                unresolved ? "Import left unresolved rows" : "Confirmed membership change",
                changeId, "LOCAL_MANUAL", null, rosterResult(after), at);
        saveCompleteness(row);
    }

    public RosterCompleteness rosterBeforeReview(long actor, String organization, LocalDateTime at) {
        return currentRoster(actor, organization, at);
    }

    public void confirmReviewedRoster(long actor, RosterCompleteness before, String changeId, String reason,
                                      String reference, LocalDateTime at) {
        String organization = before.organizationId();
        var row = business.completeness(organization);
        if (!before.version().equals(rosterView(row, organization, before.membershipVersion(), at).version()))
            throw problem(HttpStatus.CONFLICT, "person-plan-stale");
        if (row == null) {
            row = new PersonRows.RosterCompleteness();
            row.setOrganizationId(organization);
        }
        var version = businessScopes.membershipVersion(organization, at);
        row.setStatus("COMPLETE");
        row.setConfirmedMembershipVersion(version);
        row.setConfirmedAt(at);
        row.setConfirmedBy(actor);
        row.setSourceReference(reference);
        row.setRevision(row.getRevision() + 1);
        row.setLastChangeId(id());
        var after = rosterView(row, organization, version, at);
        journal.persist(actor, "confirmReviewedPartyRoster", organization, changeId, version, row.getLastChangeId(),
                "ROSTER_COMPLETE", row.getRevision(), "CONFIRM", before, after, reason, reference,
                "LOCAL_MANUAL", null, rosterResult(after), at);
        saveCompleteness(row);
        ManagedPersonService.recheckBeforeCommit(() -> {
            if (!version.equals(businessScopes.membershipVersion(organization, mapper.now())))
                throw problem(HttpStatus.CONFLICT, "person-plan-stale");
        });
    }

}
