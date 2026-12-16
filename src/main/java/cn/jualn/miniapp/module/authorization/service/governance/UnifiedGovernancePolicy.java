package cn.jualn.miniapp.module.authorization.service.governance;

import cn.jualn.miniapp.module.person.api.PersonBusinessScope;
import cn.jualn.miniapp.module.authorization.service.access.TransactionalAuthorization;
import cn.jualn.miniapp.module.authorization.service.catalog.UnifiedDutyCatalog;
import cn.jualn.miniapp.module.authorization.service.duty.PlatformDutyPolicy;
import cn.jualn.miniapp.module.authorization.service.duty.UnifiedDutyReader;

import cn.jualn.miniapp.module.authorization.model.DutyOperations;

import static cn.jualn.miniapp.module.authorization.support.UnifiedProblems.*;

import cn.jualn.miniapp.module.authorization.mapper.RbacMapper;
import cn.jualn.miniapp.module.authorization.model.RbacModels;
import cn.jualn.miniapp.module.authorization.support.RbacProblems;
import cn.jualn.miniapp.module.authorization.support.RbacTime;
import cn.jualn.miniapp.module.authorization.mapper.UnifiedMapper;

import cn.jualn.miniapp.module.person.service.access.PersonAuthorityGate;

import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static cn.jualn.miniapp.module.authorization.model.UnifiedModels.Target;
import static cn.jualn.miniapp.module.authorization.model.UnifiedModels.Selection;
import static cn.jualn.miniapp.module.authorization.model.UnifiedModels.Source;

/** Current snapshot and common selection/authority rules; no transaction is opened here. */
record UnifiedGovernancePolicy(UnifiedMapper mapper, RbacMapper rbac, TransactionalAuthorization locks,
        UnifiedDutyCatalog duties, UnifiedDutyReader reader, PersonBusinessScopes persons) {
    record Context(long epoch, LocalDateTime at, RbacModels.Decision actor) {
    }

    Context open(long actor, boolean write) {
        long epoch = locks.begin(write ? PersonAuthorityGate.Access.EXCLUSIVE : cn.jualn.miniapp.module.person.service.access.PersonAuthorityGate.Access.SHARED);
        var now = rbac.now();
        var decision = locks.current(actor, now);
        if (!decision.accountEligible() || decision.source() != RbacModels.Source.ASSIGNMENT) throw forbidden();
        return new Context(epoch, now, decision);
    }

    RbacModels.Grant root(RbacModels.Decision d) {
        return d.grants().stream().filter(g -> d.owns(g.assignmentId())).findFirst().orElse(null);
    }

    RbacModels.Subject target(long user) {
        var s = rbac.subject(user);
        if (s == null || s.getDeletedAt() != null) throw missing();
        if (!"ASSIGNMENT".equals(s.getSource())) throw forbidden();
        return s;
    }

    boolean canGovern(long actor, PersonBusinessScope s, LocalDateTime at) {
        if (s.grantedBy() != actor || s.authorityId() == null) return false;
        var a = mapper.authority(s.authorityId());
        return a != null && a.getGranteeUserId() == actor && "ACTIVE".equals(reader.authorityStatus(a, at))
                && reader.list(a.getCeilings(), Selection.class).stream().anyMatch(x -> covers(x, reader.decode(s.selection(), Selection.class)));
    }

    void selection(Selection s, LocalDateTime at, boolean checkFuture) {
        var t = duties.template(s.dutyCode());
        if (!ready(s.dutyCode())) throw unavailable();
        if (s.target() == null || !t.targetTypes().contains(s.target().type())) throw RbacProblems.invalid("target");
        if ((s.dutyCode().startsWith("PARTY_PERSONNEL_") || "PARTY_ORG_PERSONNEL_MANAGE".equals(s.dutyCode())) && "ORGANIZATION".equals(s.target().type())
                && !persons.isActivePartyOrganization(s.target().organizationId())) throw missing();
        if ("MENTOR".equals(t.namespace()) && "PERSON".equals(s.target().type())) persons.requireMentor(s.target().personId());
        if (checkFuture) future(expiry(s.expiresAt()), at);
        if (!PlatformDutyPolicy.matches(t, s))
            throw RbacProblems.invalid("target");
        if(Set.of("POINTS_CORRECTION", "POINTS_GRANT_CORRECT", "POINTS_GRANT_REVOKE", "POINTS_LEDGER_READ", "POINTS_APPLICATION_READ").contains(s.dutyCode())) {
            // Correction targets retained historical ownership, including archived persons/inactive organizations.
            if("PERSON".equals(s.target().type()) && persons.lifecycle(s.target().personId())==null
                    || "ORGANIZATION".equals(s.target().type()) && persons.organizationFact(s.target().organizationId())==null) throw missing();
        } else checkTarget(s.target());
        if (!DutyOperations.audience(s.dutyCode()) && s.audienceTargets() != null)
            throw RbacProblems.invalid("audienceTargets");
        if (s.audienceTargets() != null) for (var target : s.audienceTargets()) checkTarget(target);
    }

    void checkTarget(Target t) {
        if ("ORGANIZATION".equals(t.type())) persons.requireOrganization(t.organizationId());
        else if ("PERSON".equals(t.type())) {
            persons.requirePerson(t.personId());
        } else if (!"PLATFORM".equals(t.type())) throw RbacProblems.invalid("target");
    }

    boolean covers(Selection ceiling, Selection requested) {
        if(DutyOperations.growth(requested.dutyCode()) && !ceiling.target().equals(requested.target()))return false;
        if (!ceiling.dutyCode().equals(requested.dutyCode()) || !targetCovers(ceiling.target(), requested.target())
                || expiry(requested.expiresAt()).isAfter(expiry(ceiling.expiresAt()))) return false;
        if (!DutyOperations.audience(ceiling.dutyCode())) return requested.audienceTargets() == null;
        var allowed = ceiling.audienceTargets() == null ? List.of(ceiling.target()) : ceiling.audienceTargets();
        var wanted = requested.audienceTargets() == null ? List.of(requested.target()) : requested.audienceTargets();
        return wanted.stream().allMatch(t -> allowed.stream().anyMatch(a -> targetCovers(a, t)));
    }

    boolean targetCovers(Target outer, Target inner) {
        return "PLATFORM".equals(outer.type()) || outer.equals(inner);
    }

    boolean ready(String code) {
        return duties.ready(code, rbac.permissions(), rbac.roles());
    }

    LocalDateTime expiry(String value) {
        var t = RbacTime.expiry(value);
        if (t == null) throw RbacProblems.invalid("expiresAt");
        return t;
    }

    void future(LocalDateTime expiry, LocalDateTime at) {
        if (!expiry.isAfter(at)) throw RbacProblems.invalid("expiresAt");
    }

}
