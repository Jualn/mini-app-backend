package cn.jualn.miniapp.module.person.service.facts;

import cn.jualn.miniapp.module.person.model.PersonFactPage;
import cn.jualn.miniapp.module.person.model.PersonScopeGrant;
import cn.jualn.miniapp.module.person.model.PersonScopeGrant.Domain;
import cn.jualn.miniapp.module.person.model.PersonScopeGrant.Reason;
import cn.jualn.miniapp.module.person.model.PersonScopeGrant.ScopeChange;
import cn.jualn.miniapp.module.person.model.PersonScopeGrant.Target;
import cn.jualn.miniapp.module.person.model.PersonnelQueryModels.Resource;
import static cn.jualn.miniapp.module.person.service.access.PersonAuthentication.selfAccount;
import static cn.jualn.miniapp.module.person.service.access.PersonAuthentication.userId;
import static cn.jualn.miniapp.module.person.service.facts.FactCommandEvidence.reason;
import static cn.jualn.miniapp.module.person.service.facts.FactCommandEvidence.text;
import static cn.jualn.miniapp.module.person.service.facts.PersonFactJournal.key;
import static cn.jualn.miniapp.module.person.service.facts.PersonFactJournal.one;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.id;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.page;

import cn.jualn.miniapp.module.person.service.access.PersonAuthentication;
import org.springframework.transaction.annotation.Isolation;
import cn.jualn.miniapp.module.person.entity.PersonRows;
import cn.jualn.miniapp.module.person.mapper.PersonMapper;

import java.time.LocalDateTime;

import java.util.List;
import java.util.Set;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static cn.jualn.miniapp.module.person.PersonProblems.conflict;
import static cn.jualn.miniapp.module.person.PersonProblems.denied;
import static cn.jualn.miniapp.module.person.PersonProblems.invalid;
import static cn.jualn.miniapp.module.person.PersonProblems.missing;
import static cn.jualn.miniapp.module.person.PersonProblems.unavailable;

/** Person scope administration and revocation over the existing authority and receipt rules. */
@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.REPEATABLE_READ)
public class PersonScopeGovernance {
    private final PersonMapper mapper;
    private final PersonFactReaders readers;
    private final PersonAuthentication authentication;
    private final PersonFactJournal journal;
    private final PersonFactAccess access;

    public PersonFactPage<PersonScopeGrant> scopes(long actor, int page, int size, Long grantee, Domain domain) {
        page(page, size);
        var c = readers.open(actor);
        scopeCapability(actor, false, c.evaluatedAt());
        controlPresent(actor, c.evaluatedAt());
        return new PersonFactPage<>(mapper.scopePage(actor, readers.rootOwner(actor, c.evaluatedAt()), c.evaluatedAt(), grantee, domain == null ? null : domain.name(), size, (long) (page - 1) * size).stream().map(s -> PersonProjection.scope(s, c.evaluatedAt())).toList(), page, size, mapper.scopeCount(actor, readers.rootOwner(actor, c.evaluatedAt()), c.evaluatedAt(), grantee, domain == null ? null : domain.name()));
    }

    public Resource<PersonScopeGrant> scope(long actor, String id) {
        var c = readers.open(actor);
        scopeCapability(actor, false, c.evaluatedAt());
        var row = scopeRow(id);
        control(actor, row, c.evaluatedAt());
        return journal.result(PersonProjection.scope(row, c.evaluatedAt()), 200, null);
    }

    public Resource<PersonScopeGrant> revoke(long actor, String id, Reason command, String key, String match) {
        reason(command.reason(), command.verificationReference());
        key(key);
        var c = readers.open(cn.jualn.miniapp.module.person.service.access.PersonAuthorityGate.Access.EXCLUSIVE, actor);
        var now = c.evaluatedAt();
        scopeCapability(actor, true, now);
        var row = scopeRow(id);
        selfAccount(actor, row.getGranteeUserId());
        control(actor, row, now);
        String op = "revokePersonManagementScope";
        var prior = journal.receipt(actor, op, id, key, command, PersonScopeGrant.class);
        if (prior != null) return prior;
        var before = PersonProjection.scope(row, now);
        journal.etag(match, before);
        if (!PersonFactReaders.live(row, now)) throw conflict();
        row.setRevokedAt(now);
        row.setRevokedBy(actor);
        row.setRevokeReason(command.reason());
        row.setRevision(Math.addExact(row.getRevision(), 1));
        row.setLastEventId(id());
        row.setCurrentSlot(null);
        var after = PersonProjection.scope(row, now);
        var result = journal.result(after, 200, null);
        journal.persist(actor, op, id, key, command, row.getLastEventId(), "SCOPE", row.getRevision(), "REVOKE", before, after, command.reason(), command.verificationReference(), row.getSource(), null, result, now);
        one(mapper.revokeScope(row));
        one(mapper.advanceEpoch(Long.parseLong(c.authorityVersion())));
        scopeCapability(actor, true, mapper.now());
        now = mapper.now();
        control(actor, row, now);
        return result;
    }

    private void scopeCapability(long actor, boolean write, LocalDateTime at) {
        authentication.require(actor, "ORGANIZATION", write ? "person-scope:manage" : "person-scope:read", at);
    }

    private PersonRows.Scope scopeRow(String id) {
        var r = mapper.scope(id);
        if (r == null || !"OPERATE".equals(r.getMode())) throw missing();
        if (mapper.corruptScopes(r.getGranteeUserId()) != 0) throw unavailable();
        return r;
    }

    private void controlPresent(long actor, LocalDateTime now) {
        if (readers.rootOwner(actor, now)) return;
        if (scopes(actor).stream().noneMatch(s -> "ADMINISTER".equals(s.getMode()) && PersonFactReaders.live(s, now)))
            throw denied();
    }

    private PersonRows.Scope control(long actor, PersonRows.Scope requested, LocalDateTime now) {
        if (readers.rootOwner(actor, now)) return null;
        return scopes(actor).stream().filter(a -> "ADMINISTER".equals(a.getMode()) && PersonFactReaders.live(a, now) && a.getDomain().equals(requested.getDomain()) && PersonFactReaders.actions(a).containsAll(PersonFactReaders.actions(requested))
                        && (a.getTargetType().equals(requested.getTargetType()) && a.getTargetId().equals(requested.getTargetId()) || "DIRECTORY".equals(a.getTargetType()) && "ORGANIZATION".equals(a.getDomain()) && "ORGANIZATION".equals(requested.getTargetType())))
                .findFirst().orElseThrow(PersonScopeGovernance::hidden);
    }

    private static RuntimeException hidden() {
        return missing();
    }

    public static String targetId(Target target) {
        return "PERSON".equals(target.type()) ? target.personId() : target.organizationId();
    }

    private List<PersonRows.Scope> scopes(long actor) {
        if (mapper.corruptScopes(actor) != 0) throw unavailable();
        return mapper.actorScopes(actor);
    }

    public static void validate(ScopeChange c) {
        if (c == null || c.target() == null || c.actionSet() == null || c.actionSet().domain() == null)
            throw invalid("target");
        reason(c.reason(), c.verificationReference());
        userId(c.granteeUserId());
        if (!Set.of("PERSON", "ORGANIZATION").contains(c.target().type()) || targetId(c.target()) == null)
            throw invalid("target");
        if ("PERSON".equals(c.target().type())) text(c.target().personId(), 128, "personId", false);
        if (c.actionSet().actions().isEmpty() || c.actionSet().actions().stream().distinct().count() != c.actionSet().actions().size() || c.actionSet().actions().stream().anyMatch(a -> !PersonFactReaders.supported(c.actionSet().domain(), a)))
            throw invalid("actions");
    }

}
