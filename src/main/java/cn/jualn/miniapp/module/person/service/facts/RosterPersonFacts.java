package cn.jualn.miniapp.module.person.service.facts;

import static cn.jualn.miniapp.module.person.service.facts.PersonFactJournal.one;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.id;

import cn.jualn.miniapp.module.person.service.support.PersonnelJournal;
import cn.jualn.miniapp.module.person.service.support.PersonnelValues;
import org.springframework.transaction.annotation.Isolation;
import cn.jualn.miniapp.module.person.bo.PersonBO.LocalMembership;
import cn.jualn.miniapp.module.person.bo.PersonBO.Verification;
import cn.jualn.miniapp.module.person.entity.PersonRows;
import cn.jualn.miniapp.module.person.mapper.PersonMapper;

import java.util.ArrayList;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static cn.jualn.miniapp.module.person.PersonProblems.conflict;
import static cn.jualn.miniapp.module.person.PersonProblems.unavailable;

/** Fact initialization used by a roster transaction; bootstrap identity and member changes remain atomic. */
@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.REPEATABLE_READ)
public class RosterPersonFacts {
    private final PersonMapper mapper;
    private final PersonCatalog catalog;
    private final PersonnelJournal qualificationJournal;
    private final PersonOrganizations organizationFacts;
    private final PersonFactHeads heads;
    private final PersonMembershipFacts membershipFacts;

    public void initializeRosterPerson(long operator, String person, String organization, String stage, String source, long sourceVersion, long approver, String key, boolean newPerson, PersonReadContext c) {
        c.requirePerson(person);
        var now = c.evaluatedAt();
        var h = heads.head(person);
        if (stage != null && !catalog.confirmed(stage) || !"ACTIVE".equals(organizationFacts.org(organization).getStatus()))
            throw PersonnelValues.conflict();
        var identity = PersonProjection.identity(person, h);
        if (newPerson && stage != null) {
            if (h != null && (!"UNKNOWN".equals(h.getIdentityVerification()) || h.getCurrentRecordId() != null)
                    || mapper.historyCount(person, true) != 0) throw PersonnelValues.conflict();
            h = heads.mutable(person, h);
            h.setRevision(Math.addExact(h.getRevision(), 1));
            String event = id();
            h.setLastChangeId(event);
            h.setIdentityChangeId(event);
            h.setIdentityVerification("VERIFIED");
            h.setIdentityPresence("RECORDED");
            h.setCurrentRecordId(event);
            h.setStageId(stage);
            h.setIdentityStatus("ACTIVE");
            h.setIdentityValidFrom(now);
            h.setIdentityValidUntil(null);
            h.setIdentityVerifiedBy(approver);
            h.setIdentityVerifiedAt(now);
            qualificationJournal.append(operator, "ROSTER_IDENTITY", person, key, source, event, "PERSON", h.getRevision(), identity,
                    PersonProjection.identity(person, h), "Verified roster import", source, "ROSTER_IMPORT", source, sourceVersion, approver, now, 200, null);
            heads.saveHead(h);
            one(mapper.openExperience(new PersonMapper.Experience(event, person, stage, null, null, null)));
        }
        h = heads.mutable(person, h);
        var rows = new ArrayList<>(mapper.memberships(person));
        var before = membershipFacts.membershipEvidence(person, h, rows);
        var localBefore = membershipFacts.localProjection(person, organization, h, rows, now);
        var member = rows.stream().filter(m -> organization.equals(m.getOrganizationId()) && !m.getValidFrom().isAfter(now)
                && (m.getValidUntil() == null || m.getValidUntil().isAfter(now))).findFirst().orElse(null);
        if (member == null && rows.stream().anyMatch(m -> organization.equals(m.getOrganizationId()) && m.getValidFrom().isAfter(now)))
            throw PersonnelValues.conflict();
        if (member != null) return; // Reuse the existing formal membership without re-verifying it.
        h.setRevision(Math.addExact(h.getRevision(), 1));
        String event = id();
        h.setLastChangeId(event);
        h.setMembershipChangeId(event);
        boolean added = member == null;
        var ended = new ArrayList<PersonRows.Membership>();
        if (added) {
            for (var old : rows) if (organization.equals(old.getOrganizationId())) ended.add(old);
            rows.removeAll(ended);
            member = new PersonRows.Membership();
            member.setId(id());
            member.setPersonId(person);
            member.setOrganizationId(organization);
            member.setValidFrom(now);
            member.setCreatedEventId(event);
            rows.add(member);
        }
        var fact = new LocalMembership(person, organization, Verification.VERIFIED, "PRESENT", member.getId(), member.getValidFrom(),
                Long.toString(h.getRevision()), Long.toString(approver), now);
        qualificationJournal.append(operator, "ROSTER_MEMBERSHIP", person, key, source, event, "PERSON", h.getRevision(), before, membershipFacts.membershipEvidence(person, h, rows),
                "Verified roster import", source, "ROSTER_IMPORT", source, sourceVersion, approver, now, 200, null, organization, localBefore, new PersonFactJournal.LocalAudit(added ? "JOIN" : "VERIFY_PRESENT", fact));
        for (var old : ended) one(mapper.endMembership(old.getId(), event));
        if (added) one(mapper.insertMembership(member));
        var positive = new PersonRows.LocalMembership();
        positive.setPersonId(person);
        positive.setOrganizationId(organization);
        positive.setPresence("PRESENT");
        positive.setMembershipId(member.getId());
        positive.setVerifiedBy(approver);
        positive.setVerifiedAt(now);
        positive.setLastEventId(event);
        int count = mapper.saveLocalMembership(positive);
        if (count != 1 && count != 2) throw unavailable();
        heads.saveHead(h);
    }

}
