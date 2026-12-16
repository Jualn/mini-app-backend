package cn.jualn.miniapp.module.authorization.service.governance;

import cn.jualn.miniapp.module.authorization.mapper.PreviewRow;

import cn.jualn.miniapp.module.authorization.service.access.TransactionalAuthorization;
import cn.jualn.miniapp.module.authorization.service.catalog.RbacCatalog;
import cn.jualn.miniapp.module.authorization.service.catalog.UnifiedDutyCatalog;
import cn.jualn.miniapp.module.authorization.service.duty.UnifiedDutyReader;

import cn.jualn.miniapp.module.authorization.service.governance.UnifiedDutyViews.Page;

import static cn.jualn.miniapp.module.authorization.support.UnifiedProblems.*;

import cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal;
import cn.jualn.miniapp.module.authorization.mapper.RbacMapper;
import cn.jualn.miniapp.module.authorization.model.RbacModels;
import cn.jualn.miniapp.module.authorization.support.RbacProblems;
import cn.jualn.miniapp.module.authorization.support.RbacTime;
import cn.jualn.miniapp.module.authorization.mapper.UnifiedMapper;

import cn.jualn.miniapp.module.person.service.access.PersonAuthorityGate;

import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Isolation;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.UUID;

import static cn.jualn.miniapp.module.authorization.model.UnifiedModels.Selection;
import static cn.jualn.miniapp.module.authorization.model.UnifiedModels.Intent;
import static cn.jualn.miniapp.module.authorization.model.UnifiedModels.Commit;
import static cn.jualn.miniapp.module.authorization.model.UnifiedModels.AuthorityRequest;
import static cn.jualn.miniapp.module.authorization.model.UnifiedModels.Impact;
import static cn.jualn.miniapp.module.authorization.model.UnifiedModels.Preview;
import static cn.jualn.miniapp.module.authorization.model.UnifiedModels.Receipt;
import static cn.jualn.miniapp.module.authorization.model.UnifiedModels.Authority;
import static cn.jualn.miniapp.module.authorization.model.UnifiedModels.Binding;
import cn.jualn.miniapp.module.authorization.mapper.AuthorityRow;

/**
 * One MySQL owner transaction for existing RBAC effects, Person-owned scopes, provenance, audit and fixed receipts.
 */
@Service
@Transactional(propagation = Propagation.REQUIRES_NEW, isolation = Isolation.REPEATABLE_READ)
public class UnifiedAuthorizationService {

    private final AdminAuditJournal managementAudit;
    private final UnifiedMapper mapper;
    private final RbacMapper rbac;
    private final TransactionalAuthorization locks;
    private final RbacCatalog catalog;
    private final UnifiedDutyCatalog duties;
    private final UnifiedDutyReader reader;
    private final PersonBusinessScopes persons;
    private final UnifiedCommandReceipts receipts;
    private final UnifiedGovernancePolicy policy;
    private final UnifiedDutyViews views;

    public UnifiedAuthorizationService(AdminAuditJournal managementAudit, UnifiedMapper mapper, RbacMapper rbac,
            TransactionalAuthorization locks, RbacCatalog catalog,
            UnifiedDutyCatalog duties, UnifiedDutyReader reader, PersonBusinessScopes persons) {
        this.managementAudit = managementAudit;
        this.mapper = mapper;
        this.rbac = rbac;
        this.locks = locks;
        this.catalog = catalog;
        this.duties = duties;
        this.reader = reader;
        this.persons = persons;
        this.receipts = new UnifiedCommandReceipts(mapper, reader, managementAudit);
        this.policy = new UnifiedGovernancePolicy(mapper, rbac, locks, duties, reader, persons);
        this.views = new UnifiedDutyViews(mapper, reader);
    }

    public Authority grantAuthority(long actor, AuthorityRequest request, String key) {
        request = normalize(request);
        key(key);
        var c = policy.open(actor, true);
        var root = requireRoot(c.actor());
        long user = user(request.granteeUserId());
        self(actor, user);
        locks.begin(cn.jualn.miniapp.module.person.service.access.PersonAuthorityGate.Access.EXCLUSIVE, actor, user);
        policy.target(user);
        managementAudit.confirmed(actor, "grantDelegationAuthority", "AUTHORIZATION", Long.toString(user));
        if (!reader.eligible(user, c.at())) throw forbidden();
        var prior = receipts.replay(actor, "grantDelegationAuthority", Long.toString(user), key, request, Authority.class);
        if (prior != null) return prior;
        var expires = policy.expiry(request.expiresAt());
        policy.future(expires, c.at());
        var bindings = new ArrayList<Binding>();
        for (var s : request.ceilings()) {
            policy.selection(s, c.at(), true);
            if (policy.expiry(s.expiresAt()).isAfter(expires)) throw RbacProblems.invalid("expiresAt");
            if ("SAME_ORGANIZATION_MEMBERS".equals(request.recipientRule())) {
                if (!"ORGANIZATION".equals(s.target().type())) throw forbidden();
                bind(bindings, actor, s.target().organizationId(), c.at());
                bind(bindings, user, s.target().organizationId(), c.at());
            }
        }
        if (!Set.of("SAME_ORGANIZATION_MEMBERS", "INDEPENDENT_APPROVAL").contains(request.recipientRule()))
            throw RbacProblems.invalid("recipientRule");
        var a = new AuthorityRow();
        a.setId(id());
        a.setGranteeUserId(user);
        a.setGrantedBy(actor);
        a.setRootAssignmentId(root.assignmentId());
        a.setCeilings(reader.encode(request.ceilings()));
        a.setMemberBindings(reader.encode(bindings.stream().distinct().toList()));
        a.setRecipientRule(request.recipientRule());
        a.setGrantedAt(c.at());
        a.setExpiresAt(expires);
        a.setReason(request.reason());
        a.setRevision(1);
        a.setChangeId(id());
        one(mapper.insertAuthority(a));
        var response = views.authorityWithoutProof(a, "ACTIVE");
        managementAudit.delegation(delegationAudit(a), request.ceilings(), bindings, actor, a.getChangeId(), "GRANT", c.at());
        receipts.save(a.getChangeId(), actor, "grantDelegationAuthority", Long.toString(user), key, request, response, a, c.at());
        revise(user, c.at());
        persons.advance(c.epoch());
        var finalAt = rbac.now();
        requireRoot(locks.current(actor, finalAt));
        policy.future(expires, finalAt);
        if (!"ACTIVE".equals(reader.authorityStatus(a, finalAt))) throw unavailable();
        beforeCommit(() -> {
            var at = rbac.now();
            requireRoot(locks.current(actor, at));
            policy.future(expires, at);
            if (!"ACTIVE".equals(reader.authorityStatus(a, at))) throw unavailable();
        });
        return response;
    }

    public Preview preview(long actor, Intent intent, String key) {
        intent = normalize(intent);
        key(key);
        var c = policy.open(actor, true);
        intent = resolveDeadlines(intent, c.actor(), c.at());
        authorize(actor, c.actor(), intent, c.at(), true);
        String target = intentTarget(intent);
        var prior = receipts.replay(actor, "previewDutyChange", target, key, intent, Preview.class);
        if (prior != null) return prior;
        var row = new PreviewRow();
        row.setId(id());
        row.setActor(actor);
        row.setIntentJson(reader.encode(intent));
        row.setSnapshotHash(snapshot(c.actor(), intent, c.at()));
        row.setCreatedAt(c.at());
        row.setExpiresAt(c.at().plusMinutes(5));
        one(mapper.insertPreview(row));
        var impacts = impacts(intent, c.at());
        var first = views.page(actor, "preview:" + row.getId(), impacts, 20, null, c.at(), row.getSnapshotHash());
        var result = preview(row, c.actor(), first);
        receipts.save(id(), actor, "previewDutyChange", target, key, intent, result, row, c.at());
        return result;
    }

    public Preview preview(long actor, String id, int size, String cursor) {
        var c = policy.open(actor, false);
        var row = previewRow(actor, id);
        var intent = reader.decode(row.getIntentJson(), Intent.class);
        authorize(actor, c.actor(), intent, c.at(), false);
        fresh(row, c.actor(), intent, c.at());
        var p = views.page(actor, "preview:" + row.getId(), impacts(intent, c.at()), size, cursor, c.at(), row.getSnapshotHash());
        return preview(row, c.actor(), p);
    }

    public Receipt commit(long actor, Commit command, String key) {
        command = new Commit(command.previewId(), normalize(command.intent()));
        key(key);
        var c = policy.open(actor, true);
        var intent = resolveDeadlines(command.intent(), c.actor(), c.at());
        command = new Commit(command.previewId(), intent);
        authorize(actor, c.actor(), intent, c.at(), false);
        var prior = receipts.replay(actor, "commitDutyChange", intentTarget(intent), key, command, Receipt.class);
        if (prior != null) return prior;
        var row = previewRow(actor, command.previewId());
        if (!receipts.fingerprint(intent).equals(receipts.fingerprint(reader.decode(row.getIntentJson(), Intent.class)))) throw stale();
        fresh(row, c.actor(), intent, c.at());
        authorize(actor, c.actor(), intent, c.at(), true);
        managementAudit.confirmed(actor, "commitDutyChange", "AUTHORIZATION", intentTarget(intent));
        String change = id();
        var assignments = new ArrayList<String>();
        var scopes = new ArrayList<String>();
        var audit = new ArrayList<cn.jualn.miniapp.module.person.bo.PersonBusinessScopeBO.Scope>();
        long changedUser;
        if ("GRANT".equals(intent.kind()) || "REPLACE".equals(intent.kind())) {
            long user = user(intent.granteeUserId());
            changedUser = user;
            locks.begin(PersonAuthorityGate.Access.EXCLUSIVE, actor, user);
            revise(user, c.at());
            if ("REPLACE".equals(intent.kind())) revokeComplete(actor, persons.scope(intent.sourceId()), intent.reason(), change, c.at());
            var root = policy.root(c.actor());
            AuthorityRow authority = root == null ? mapper.authority(intent.authorityId()) : null;
            for (var s : intent.items()) {
                var t = duties.template(s.dutyCode());
                var a = new RbacModels.Assignment();
                a.setId(id());
                a.setUserId(user);
                a.setRoleCode(t.roleCode());
                a.setNamespace(t.namespace());
                a.setScopeType("GLOBAL");
                a.setGrantedAt(c.at());
                a.setExpiresAt(policy.expiry(s.expiresAt()));
                a.setVersion(id());
                a.setGrantChangeId(id());
                a.setDutyAssignment(true);
                one(mapper.insertAssignment(a));
                rbacAudit(actor, a, null, change, c.at());
                assignments.add(a.getId());
                var bindings = new ArrayList<Binding>();
                if (authority != null && "SAME_ORGANIZATION_MEMBERS".equals(authority.getRecipientRule()))
                    bind(bindings, user, s.target().organizationId(), c.at());
                var scope = new cn.jualn.miniapp.module.person.bo.PersonBusinessScopeBO.Scope(id(), user, s.dutyCode(), a.getId(), authority == null ? null : authority.getId(), root == null ? null : root.assignmentId(),
                        reader.encode(s), reader.encode(bindings), actor, c.at(), a.getExpiresAt(), change, null, null, null);
                persons.grant(scope);
                scopes.add(scope.id());
                audit.add(scope);
                managementAudit.unifiedScope(scopeAudit(scope), s, bindings, actor, change, "GRANT", c.at());
            }
        } else {
            var affected = affected(intent);
            changedUser = sourceUser(intent);
            locks.begin(PersonAuthorityGate.Access.EXCLUSIVE, actor, changedUser);
            revise(changedUser, c.at());
            if ("DELEGATION_AUTHORITY".equals(intent.sourceType())) {
                var authority = mapper.authority(intent.sourceId());
                one(mapper.revokeAuthority(intent.sourceId(), actor, intent.reason(), c.at()));
                managementAudit.delegation(delegationAudit(authority), reader.list(authority.getCeilings(), Selection.class), reader.list(authority.getMemberBindings(), Binding.class), actor, change, "REVOKE", c.at());
            } else if ("AUTHORIZATION".equals(intent.sourceType())) {
                assignments.add(persons.scope(intent.sourceId()).assignmentId());
                revokeComplete(actor, persons.scope(intent.sourceId()), intent.reason(), change, c.at());
            } else if ("SCOPE".equals(intent.sourceType()))
                persons.revoke(intent.sourceId(), actor, intent.reason(), c.at());
            else {
                var a = rbac.assignment(intent.sourceId());
                if (a == null) throw missing();
                var before = reader.decode(reader.encode(a), RbacModels.Assignment.class);
                String next = id(), revoke = id();
                one(rbac.revoke(a.getId(), a.getVersion(), next, revoke, c.at()));
                a.setVersion(next);
                a.setRevokedAt(c.at());
                a.setRevokeChangeId(revoke);
                rbacAudit(actor, a, before, change, c.at());
                assignments.add(a.getId());
            }
            for (var s : affected) {
                scopes.add(s.id());
                audit.add(s);
                if (!"AUTHORIZATION".equals(intent.sourceType()))
                    managementAudit.unifiedScope(scopeAudit(s), reader.decode(s.selection(), Selection.class), reader.list(s.memberBindings(), Binding.class), actor, change,
                            "SCOPE".equals(intent.sourceType()) ? "REVOKE" : "INVALIDATE", c.at());
            }
        }
        var version = policy.target(changedUser).getVersion();
        var response = new Receipt(change, version, "ATOMIC", RbacTime.wire(c.at()), List.copyOf(assignments), List.copyOf(scopes));
        receipts.save(change, actor, "commitDutyChange", intentTarget(intent), key, command, response, audit, c.at());
        persons.advance(c.epoch());
        var finalAt = rbac.now();
        var current = locks.current(actor, finalAt);
        if (!current.accountEligible()) throw forbidden();
        // Effects may revoke the requested source, so final permission checks use the surviving ROOT or issuing authority.
        if (policy.root(current) == null && ("GRANT".equals(intent.kind()) || "REPLACE".equals(intent.kind()))) authorize(actor, current, grantIntent(intent), finalAt, true);
        if ("GRANT".equals(intent.kind()) || "REPLACE".equals(intent.kind()))
            for (var s : audit) if (!"EFFECTIVE".equals(reader.reason(s, finalAt))) throw unavailable();
        var finalIntent = intent;
        beforeCommit(() -> {
            var at = rbac.now();
            var decision = locks.current(actor, at);
            if (!decision.accountEligible()) throw forbidden();
            if (policy.root(decision) == null && ("GRANT".equals(finalIntent.kind()) || "REPLACE".equals(finalIntent.kind())))
                authorize(actor, decision, grantIntent(finalIntent), at, true);
            if ("GRANT".equals(finalIntent.kind()) || "REPLACE".equals(finalIntent.kind()))
                for (var scope : audit) if (!"EFFECTIVE".equals(reader.reason(scope, at))) throw unavailable();
        });
        return response;
    }

    private void authorize(long actor, RbacModels.Decision decision, Intent intent, LocalDateTime at, boolean future) {
        if (intent == null) throw RbacProblems.invalid("intent");
        if ("REPLACE".equals(intent.kind())) {
            var old = persons.scope(intent.sourceId());
            if (old == null || old.granteeUserId() != user(intent.granteeUserId())) throw missing();
            authorize(actor, decision, new Intent("REVOKE", null, null, null, "AUTHORIZATION", intent.sourceId(), intent.reason()), at, future);
            authorize(actor, decision, grantIntent(intent), at, future);
            return;
        }

        if ("GRANT".equals(intent.kind())) {
            long user = user(intent.granteeUserId());
            self(actor, user);
            var root = policy.root(decision);
            AuthorityRow a = null;
            if (root != null) {
                if (!root.assignmentId().equals(intent.authorityId())) throw forbidden();
            } else {
                a = mapper.authority(intent.authorityId());
                if (a == null || a.getGranteeUserId() != actor || !"ACTIVE".equals(reader.authorityStatus(a, at)))
                    throw forbidden();
            }
            policy.target(user);
            if (!reader.eligible(user, at)) throw forbidden();
            if (intent.items() == null || intent.items().isEmpty() || intent.items().size() > 20)
                throw RbacProblems.invalid("items");
            for (var s : intent.items()) {
                policy.selection(s, at, future);
                if (a != null) {
                    if (policy.expiry(s.expiresAt()).isAfter(a.getExpiresAt()) || reader.list(a.getCeilings(), Selection.class).stream().noneMatch(x -> policy.covers(x, s)))
                        throw forbidden();
                    if ("SAME_ORGANIZATION_MEMBERS".equals(a.getRecipientRule())) {
                        if (!"ORGANIZATION".equals(s.target().type())) throw forbidden();
                        var bindings = new ArrayList<Binding>();
                        bind(bindings, user, s.target().organizationId(), at);
                    }
                }
            }
        } else if ("REVOKE".equals(intent.kind())) {
            if ("DELEGATION_AUTHORITY".equals(intent.sourceType())) {
                requireRoot(decision);
                var a = mapper.authority(intent.sourceId());
                if (a == null) throw missing();
                self(actor, a.getGranteeUserId());
                if (future && a.getRevokedAt() != null) throw stale();
            } else {
                cn.jualn.miniapp.module.person.bo.PersonBusinessScopeBO.Scope scope;
                if (Set.of("SCOPE", "AUTHORIZATION").contains(intent.sourceType())) scope = persons.scope(intent.sourceId());
                else if ("ASSIGNMENT".equals(intent.sourceType())) {
                    var a = rbac.assignment(intent.sourceId());
                    if (a == null) throw missing();
                    if (!a.isDutyAssignment()) throw forbidden();
                    self(actor, a.getUserId());
                    if (future && !"ACTIVE".equals(a.status(at))) throw stale();
                    scope = persons.assignmentScope(a.getId());
                    if (scope == null) throw RbacProblems.unavailable();
                } else throw RbacProblems.invalid("sourceType");
                if (scope == null) throw missing();
                self(actor, scope.granteeUserId());
                if (policy.root(decision) == null && !policy.canGovern(actor, scope, at)) throw missing();
                if (future && scope.revokedAt() != null) throw stale();
            }
        } else throw RbacProblems.invalid("kind");
    }

    private static Intent grantIntent(Intent intent) {
        return new Intent("GRANT", intent.granteeUserId(), intent.items(), intent.authorityId(), null, null, intent.reason());
    }

    private void revokeComplete(long actor, cn.jualn.miniapp.module.person.bo.PersonBusinessScopeBO.Scope scope, String reason, String change, LocalDateTime at) {
        if (scope == null) throw missing();
        var assignment = rbac.assignment(scope.assignmentId());
        var paired = assignment == null ? null : persons.assignmentScope(assignment.getId());
        if (assignment == null || paired == null || !assignment.isDutyAssignment()
                || assignment.getUserId() != scope.granteeUserId()
                || !scope.id().equals(paired.id())) throw unavailable();
        persons.revoke(scope.id(), actor, reason, at);
        if (assignment.getRevokedAt() == null) {
            var before = reader.decode(reader.encode(assignment), RbacModels.Assignment.class);
            String next = id(), revoke = id();
            one(rbac.revoke(assignment.getId(), assignment.getVersion(), next, revoke, at));
            assignment.setVersion(next); assignment.setRevokedAt(at); assignment.setRevokeChangeId(revoke);
            rbacAudit(actor, assignment, before, change, at);
        }
        managementAudit.unifiedScope(scopeAudit(scope), reader.decode(scope.selection(), Selection.class), reader.list(scope.memberBindings(), Binding.class), actor, change, "REVOKE", at);
    }

    private List<cn.jualn.miniapp.module.person.bo.PersonBusinessScopeBO.Scope> affected(Intent intent) {
        if ("GRANT".equals(intent.kind())) return List.of();
        if ("DELEGATION_AUTHORITY".equals(intent.sourceType())) return persons.forAuthority(intent.sourceId());
        var s = "REPLACE".equals(intent.kind()) || "SCOPE".equals(intent.sourceType()) || "AUTHORIZATION".equals(intent.sourceType()) ? persons.scope(intent.sourceId()) : persons.assignmentScope(intent.sourceId());
        return s == null ? List.of() : List.of(s);
    }

    private List<Impact> impacts(Intent intent, LocalDateTime at) {
        var affected = affected(intent);
        var ids = affected.stream().map(cn.jualn.miniapp.module.person.bo.PersonBusinessScopeBO.Scope::id).collect(java.util.stream.Collectors.toSet());
        var result = new ArrayList<Impact>();
        for (long user : affected.stream().mapToLong(cn.jualn.miniapp.module.person.bo.PersonBusinessScopeBO.Scope::granteeUserId).distinct().toArray()) {
            for (var s : persons.forUser(user))
                if ("EFFECTIVE".equals(reader.reason(s, at))) {
                    var selection = reader.decode(s.selection(), Selection.class);
                    result.add(new Impact(Long.toString(user), s.dutyCode(), selection.target(), ids.contains(s.id()) ? "BECOMES_INEFFECTIVE" : "REMAINS_EFFECTIVE",
                            ids.contains(s.id()) && !"DELEGATION_AUTHORITY".equals(intent.sourceType()), views.source(s)));
                }
        }
        result.sort(Comparator.comparing(Impact::userId).thenComparing(Impact::dutyCode).thenComparing(i -> i.source().scopeGrantIds().get(0)));
        return result;
    }

    private String snapshot(RbacModels.Decision actor, Intent intent, LocalDateTime at) {
        var state = new ArrayList<Object>();
        state.add(actor.authorizationVersion());
        state.add(actor.catalogVersion());
        state.add(persons.epoch());
        state.add(intent);
        state.add(mapper.authorities());
        for (long user : rbac.rootUsers()) state.add(List.of(rbac.subject(user), rbac.assignments(user)));
        if ("GRANT".equals(intent.kind()) || "REPLACE".equals(intent.kind())) {
            long user = user(intent.granteeUserId());
            state.add(rbac.subject(user));
            state.add(persons.forUser(user));
        } else {
            state.add(impacts(intent, at));
            state.add(rbac.subject(sourceUser(intent)));
        }
        return receipts.fingerprint(state);
    }

    private long sourceUser(Intent intent) {
        if ("DELEGATION_AUTHORITY".equals(intent.sourceType()))
            return mapper.authority(intent.sourceId()).getGranteeUserId();
        if ("REPLACE".equals(intent.kind()) || "SCOPE".equals(intent.sourceType()) || "AUTHORIZATION".equals(intent.sourceType())) return persons.scope(intent.sourceId()).granteeUserId();
        return rbac.assignment(intent.sourceId()).getUserId();
    }

    private void fresh(PreviewRow row, RbacModels.Decision actor, Intent intent, LocalDateTime at) {
        if (!row.getExpiresAt().isAfter(at) || !row.getSnapshotHash().equals(snapshot(actor, intent, at)))
            throw stale();
    }

    private PreviewRow previewRow(long actor, String id) {
        var row = mapper.preview(id);
        if (row == null || row.getActor() != actor) throw missing();
        return row;
    }

    private Preview preview(PreviewRow row, RbacModels.Decision d, Page<Impact> p) {
        return new Preview(row.getId(), d.authorizationVersion(), RbacTime.wire(row.getCreatedAt()), RbacTime.wire(row.getExpiresAt()), true, "ATOMIC", p.items(), p.next());
    }

    private static void beforeCommit(Runnable check) {
        org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(new org.springframework.transaction.support.TransactionSynchronization() {
            @Override
            public void beforeCommit(boolean readOnly) {
                check.run();
            }
        });
    }

    private void bind(List<Binding> bindings, long user, String organization, LocalDateTime now) {
        var proof = persons.memberBinding(user, organization, now);
        if (proof == null) throw forbidden();
        bindings.add(new Binding(user, proof.personId(), proof.bindingId(), organization, proof.membershipId()));
    }

    private void revise(long user, LocalDateTime at) {
        var s = policy.target(user);
        one(rbac.revise(user, s.getVersion(), id(), at));
    }

    private RbacModels.Grant requireRoot(RbacModels.Decision d) {
        var root = policy.root(d);
        if (root == null) throw forbidden();
        return root;
    }

    private static AdminAuditJournal.DelegationAuditFacts delegationAudit(AuthorityRow row) {
        return new AdminAuditJournal.DelegationAuditFacts(
                row.getId(), row.getGranteeUserId(), row.getRootAssignmentId(), row.getGrantedAt(), row.getExpiresAt());
    }

    private void rbacAudit(long actor, RbacModels.Assignment a, RbacModels.Assignment before, String unified, LocalDateTime at) {
        String change = before == null ? a.getGrantChangeId() : a.getRevokeChangeId();
        var result = new RbacModels.Receipt(change, id(), before == null ? "GRANT" : "REVOKE", at, policy.target(a.getUserId()).getVersion(), a);
        var c = new RbacModels.Change();
        c.setId(change);
        c.setOperationId(result.operationId());
        c.setActorUserId(actor);
        c.setTargetUserId(a.getUserId());
        c.setAssignmentId(a.getId());
        c.setAction(result.action());
        c.setIdempotencyKey(id().getBytes(StandardCharsets.US_ASCII));
        c.setRequestFingerprint(receipts.fingerprint(List.of(unified, a.getId(), result.action())));
        c.setReason("Unified duty change " + unified);
        c.setBeforeSnapshot(before == null ? null : reader.encode(before));
        c.setAfterSnapshot(reader.encode(a));
        c.setReceipt(reader.encode(result));
        c.setOccurredAt(at);
        one(rbac.insertChange(c));
        managementAudit.duty(change, unified, actor, "ROLE_ASSIGNMENT", before == null ? "GRANT" : "REVOKE", Long.toString(a.getUserId()), null, "ROLE_ASSIGNMENT", a.getId(), managementAudit.tree(before), managementAudit.tree(a), at);
    }

    private Intent normalize(Intent i) {
        if (i == null) throw RbacProblems.invalid("intent");
        return new Intent(i.kind(), i.granteeUserId(), i.items() == null ? null : normalize(i.items(), true), i.authorityId(), "REPLACE".equals(i.kind()) ? null : i.sourceType(), i.sourceId(), reason(i.reason()));
    }

    private Intent resolveDeadlines(Intent intent, RbacModels.Decision decision, LocalDateTime at) {
        if (!("GRANT".equals(intent.kind()) || "REPLACE".equals(intent.kind())) || intent.items() == null
                || intent.items().stream().noneMatch(s -> s.expiresAt() == null)) return intent;
        boolean owner = policy.root(decision) != null;
        List<Selection> ceilings = List.of();
        if (!owner) {
            var authority = mapper.authority(intent.authorityId());
            if (authority == null || authority.getGranteeUserId() != decision.userId()
                    || !"ACTIVE".equals(reader.authorityStatus(authority, at))) throw forbidden();
            ceilings = reader.list(authority.getCeilings(), Selection.class).stream()
                    .filter(s -> !policy.expiry(s.expiresAt()).isAfter(authority.getExpiresAt()))
                    .toList();
        }
        var resolved = new ArrayList<Selection>();
        for (var item : intent.items()) {
            if (item.expiresAt() != null) {
                resolved.add(item);
                continue;
            }
            String deadline = owner ? UnifiedAuthorizationQueries.NO_DUTY_DEADLINE : ceilings.stream()
                    .filter(c -> policy.covers(c, withDeadline(item, c.expiresAt())))
                    .map(c -> policy.expiry(c.expiresAt())).max(Comparator.naturalOrder())
                    .map(RbacTime::wire).orElseThrow(() -> forbidden());
            resolved.add(withDeadline(item, deadline));
        }
        return new Intent(intent.kind(), intent.granteeUserId(), normalize(resolved, false),
                intent.authorityId(), intent.sourceType(), intent.sourceId(), intent.reason());
    }

    private Selection withDeadline(Selection item, String deadline) {
        return new Selection(item.dutyCode(), item.target(), deadline, item.audienceTargets());
    }

    private AuthorityRequest normalize(AuthorityRequest r) {
        return new AuthorityRequest(r.granteeUserId(), normalize(r.ceilings(), false), r.recipientRule(), RbacTime.wire(policy.expiry(r.expiresAt())), reason(r.reason()));
    }

    private List<Selection> normalize(List<Selection> values, boolean optionalDeadline) {
        if (values == null) throw RbacProblems.invalid("items");
        return values.stream().map(s -> new Selection(s.dutyCode(), s.target(), optionalDeadline && s.expiresAt() == null ? null : RbacTime.wire(policy.expiry(s.expiresAt())),
                s.audienceTargets() == null ? null : s.audienceTargets().stream().sorted(Comparator.comparing(reader::encode)).toList())).sorted(Comparator.comparing(reader::encode)).toList();
    }

    private static String reason(String value) {
        if (value == null || value.isBlank() || value.codePointCount(0, value.length()) > 2000)
            throw RbacProblems.invalid("reason");
        return value;
    }

    private static void key(String key) {
        if (key == null || !key.matches("[A-Za-z0-9_-]{1,128}")) throw RbacProblems.invalid("Idempotency-Key");
    }

    private static String intentTarget(Intent i) {
        return "GRANT".equals(i.kind()) ? i.granteeUserId() : i.sourceType() + ":" + i.sourceId();
    }

    private static long user(String value) {
        try {
            if (value == null || !value.matches("[1-9][0-9]*")) throw missing();
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            throw missing();
        }
    }

    private static void self(long actor, long target) {
        if (actor == target) throw forbidden();
    }

    private static void one(int count) {
        if (count != 1) throw unavailable();
    }

    private static String id() {
        return UUID.randomUUID().toString();
    }

    private static AdminAuditJournal.ScopeAuditFacts scopeAudit(
            cn.jualn.miniapp.module.person.bo.PersonBusinessScopeBO.Scope scope) {
        return new AdminAuditJournal.ScopeAuditFacts(scope.id(), scope.granteeUserId(), scope.dutyCode(),
                scope.assignmentId(), scope.authorityId(), scope.rootAssignmentId(), scope.grantedAt(),
                scope.expiresAt(), scope.changeId());
    }
}
