package cn.jualn.miniapp.module.person.service.facts;

import cn.jualn.miniapp.module.person.model.PersonFactPage;
import cn.jualn.miniapp.module.person.model.PersonScopeGrant.Action;
import cn.jualn.miniapp.module.person.model.PersonScopeGrant.Domain;
import cn.jualn.miniapp.module.person.model.PersonnelQueryModels.Resource;
import static cn.jualn.miniapp.module.person.service.facts.FactCommandEvidence.reason;
import static cn.jualn.miniapp.module.person.service.facts.FactCommandEvidence.text;
import static cn.jualn.miniapp.module.person.service.facts.PersonFactJournal.key;
import static cn.jualn.miniapp.module.person.service.facts.PersonFactJournal.one;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.id;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.page;

import cn.jualn.miniapp.module.person.service.access.PersonAuthentication;
import org.springframework.transaction.annotation.Isolation;
import cn.jualn.miniapp.common.web.AdminQuery;
import cn.jualn.miniapp.common.web.NameReadResult;
import cn.jualn.miniapp.common.web.NameRow;
import cn.jualn.miniapp.module.person.model.PersonOrganization;
import cn.jualn.miniapp.module.person.service.facts.ChangePersonOrganization;
import cn.jualn.miniapp.module.person.entity.PersonRows;
import cn.jualn.miniapp.module.person.mapper.PersonMapper;

import java.time.LocalDateTime;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static cn.jualn.miniapp.module.person.PersonProblems.denied;
import static cn.jualn.miniapp.module.person.PersonProblems.invalid;
import static cn.jualn.miniapp.module.person.PersonProblems.missing;
import static cn.jualn.miniapp.module.person.PersonProblems.problem;
import static cn.jualn.miniapp.module.person.PersonProblems.unavailable;

/** Owns organization directory operations, including the final scope recheck for writes. */
@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.REPEATABLE_READ)
public class PersonOrganizations {
    private final PersonMapper mapper;
    private final PersonFactReaders readers;
    private final PersonAuthentication authentication;
    private final PersonFactJournal journal;

    public PersonFactPage<PersonOrganization> organizations(long actor, int page, int size, String status) {
        page(page, size);
        if (status != null && !Set.of("ACTIVE", "INACTIVE").contains(status)) throw invalid("status");
        var c = readers.open(actor);
        capability(actor, Domain.ORGANIZATION, false, c.evaluatedAt());
        if (readers.localOrganizationDuties(actor, c.evaluatedAt()).isEmpty() && !readers.rootOwner(actor, c.evaluatedAt()) && (!readers.hasOperate(actor, Domain.ORGANIZATION, Action.READ, c.evaluatedAt()) || scopes(actor).stream().noneMatch(s -> "OPERATE".equals(s.getMode()) && "ORGANIZATION".equals(s.getDomain()) && "ORGANIZATION".equals(s.getTargetType()) && PersonFactReaders.actions(s).contains(Action.READ) && effective(s, c.evaluatedAt()))))
            throw denied();
        return new PersonFactPage<>(mapper.organizationPage(readers.localOrganizationDuties(actor, c.evaluatedAt()), actor, readers.rootOwner(actor, c.evaluatedAt()), c.evaluatedAt(), status, size, (long) (page - 1) * size).stream().map(PersonProjection::organization).toList(), page, size, mapper.organizationCount(readers.localOrganizationDuties(actor, c.evaluatedAt()), actor, readers.rootOwner(actor, c.evaluatedAt()), c.evaluatedAt(), status));
    }

    public Resource<PersonOrganization> organization(long actor, String id) {
        var c = readers.open(actor);
        capability(actor, Domain.ORGANIZATION, false, c.evaluatedAt());
        organizationScope(actor, id, Action.READ, c.evaluatedAt());
        return journal.result(PersonProjection.organization(org(id)), 200, null);
    }

    public List<NameReadResult> organizationNames(long actor, List<String> ids) {
        var c = readers.open(actor);
        capability(actor, Domain.ORGANIZATION, false, c.evaluatedAt());
        var local = readers.localOrganizationDuties(actor, c.evaluatedAt());
        boolean root = readers.rootOwner(actor, c.evaluatedAt());
        var sources = root ? List.<PersonRows.Scope>of() : scopes(actor);
        var results = new LinkedHashMap<String, NameReadResult>();
        var allowed = new ArrayList<String>();
        for (var id : ids) {
            try {
                if (root || local.contains(id) || sources.stream().anyMatch(s -> "OPERATE".equals(s.getMode())
                        && "ORGANIZATION".equals(s.getDomain()) && "ORGANIZATION".equals(s.getTargetType())
                        && id.equals(s.getTargetId()) && PersonFactReaders.actions(s).contains(Action.READ) && effective(s, c.evaluatedAt()))) {
                    allowed.add(id);
                } else {
                    results.put(id, new NameReadResult(id, "UNAVAILABLE", null, null));
                }
            } catch (RuntimeException failure) {
                results.put(id, new NameReadResult(id, "ERROR", null, AdminQuery.problem(failure)));
            }
        }
        if (!allowed.isEmpty()) {
            try {
                var names = mapper.organizationNames(allowed).stream().collect(java.util.stream.Collectors.toMap(
                        NameRow::id, java.util.function.Function.identity()));
                for (var id : allowed) {
                    var row = names.get(id);
                    results.put(id, new NameReadResult(id, row == null ? "UNAVAILABLE" : "READY", row == null ? null : row.name(), null));
                }
            } catch (RuntimeException failure) {
                var problem = AdminQuery.problem(failure);
                for (var id : allowed) {
                    results.put(id, new NameReadResult(id, "ERROR", null, problem));
                }
            }
        }
        return ids.stream().map(results::get).toList();
    }

    public Resource<PersonOrganization> createOrganization(long actor, ChangePersonOrganization command, String key) {
        validate(command, true);
        key(key);
        var c = readers.open(cn.jualn.miniapp.module.person.service.access.PersonAuthorityGate.Access.EXCLUSIVE, actor);
        var now = c.evaluatedAt();
        capability(actor, Domain.ORGANIZATION, true, now);
        directory(actor, now);
        String op = "createPersonOrganization";
        var prior = journal.receipt(actor, op, "DIRECTORY", key, command, PersonOrganization.class);
        if (prior != null) return prior;
        var row = new PersonRows.Organization();
        row.setId(id());
        row.setName(command.name());
        row.setType(command.type());
        row.setDescription(command.description());
        row.setStatus("ACTIVE");
        row.setRevision(1);
        row.setCreatedAt(now);
        row.setUpdatedAt(now);
        row.setLastChangeId(id());
        var after = PersonProjection.organization(row);
        var result = journal.result(after, 201, "/v1/admin/organizations/" + row.getId());
        journal.persist(actor, op, "DIRECTORY", key, command, row.getLastChangeId(), "ORGANIZATION", 1, "CREATE", null, after, command.reason(), command.verificationReference(), "LOCAL_MANUAL", null, result, now);
        one(mapper.insertOrganization(row));
        one(mapper.advanceEpoch(Long.parseLong(c.authorityVersion())));
        capability(actor, Domain.ORGANIZATION, true, mapper.now());
        now = mapper.now();
        directory(actor, now);
        return result;
    }

    public Resource<PersonOrganization> updateOrganization(long actor, String id, ChangePersonOrganization command, String key, String match) {
        validate(command, false);
        key(key);
        var c = readers.open(cn.jualn.miniapp.module.person.service.access.PersonAuthorityGate.Access.EXCLUSIVE, actor);
        var now = c.evaluatedAt();
        capability(actor, Domain.ORGANIZATION, true, now);
        organizationScope(actor, id, Action.MAINTAIN, now);
        var row = org(id);
        String op = "updatePersonOrganization";
        var prior = journal.receipt(actor, op, id, key, command, PersonOrganization.class);
        if (prior != null) return prior;
        var before = PersonProjection.organization(row);
        journal.etag(match, before);
        if (command.type() != null) row.setType(command.type());
        if (command.name() != null) row.setName(command.name());
        if (command.description() != null) row.setDescription(command.description());
        if (command.status() != null) row.setStatus(command.status());
        row.setRevision(Math.addExact(row.getRevision(), 1));
        row.setUpdatedAt(now);
        row.setLastChangeId(id());
        var after = PersonProjection.organization(row);
        var result = journal.result(after, 200, null);
        journal.persist(actor, op, id, key, command, row.getLastChangeId(), "ORGANIZATION", row.getRevision(), "EDIT", before, after, command.reason(), command.verificationReference(), "LOCAL_MANUAL", null, result, now);
        one(mapper.updateOrganization(row));
        one(mapper.advanceEpoch(Long.parseLong(c.authorityVersion())));
        capability(actor, Domain.ORGANIZATION, true, mapper.now());
        now = mapper.now();
        organizationScope(actor, id, Action.MAINTAIN, now);
        return result;
    }

    PersonRows.Organization org(String id) {
        var r = mapper.organization(id);
        if (r == null) throw missing();
        return r;
    }

    void organizationScope(long actor, String organization, Action action, LocalDateTime now) {
        if (action == Action.READ && readers.localOrganizationDuty(actor, organization, now)) return;
        if (readers.rootOwner(actor, now)) return;
        if (scopes(actor).stream().noneMatch(s -> "OPERATE".equals(s.getMode()) && "ORGANIZATION".equals(s.getDomain()) && "ORGANIZATION".equals(s.getTargetType()) && organization.equals(s.getTargetId()) && PersonFactReaders.actions(s).contains(action) && effective(s, now)))
            throw missing();
    }

    private void directory(long actor, LocalDateTime now) {
        if (readers.rootOwner(actor, now)) return;
        if (scopes(actor).stream().noneMatch(s -> "ADMINISTER".equals(s.getMode()) && "ORGANIZATION".equals(s.getDomain()) && "DIRECTORY".equals(s.getTargetType()) && PersonFactReaders.actions(s).contains(Action.MAINTAIN) && PersonFactReaders.live(s, now)))
            throw denied();
    }

    private List<PersonRows.Scope> scopes(long actor) {
        if (mapper.corruptScopes(actor) != 0) throw unavailable();
        return mapper.actorScopes(actor);
    }

    private boolean effective(PersonRows.Scope s, LocalDateTime now) {
        return PersonFactReaders.live(s, now) && ("ROOT_OWNER".equals(s.getSource()) || PersonFactReaders.live(mapper.scope(s.getAuthorityGrantId()), now));
    }

    private void capability(long actor, Domain domain, boolean write, LocalDateTime at) {
        authentication.require(actor, domain.name(), domain == Domain.IDENTITY ? (write ? "identity:map-manage" : "identity:read") : (write ? "organization:map-manage" : "organization:read"), at);
    }

    public static void validate(ChangePersonOrganization c, boolean create) {
        reason(c.reason(), c.verificationReference());
        if (c.name() != null || create) text(c.name(), 120, "name", false);
        if (c.description() != null || create) text(c.description(), 2000, "description", true);
        if (c.type() != null && !Set.of("PARTY_COMMITTEE", "PARTY_GENERAL_BRANCH", "PARTY_BRANCH", "GENERAL_UNIT", "UNCLASSIFIED").contains(c.type()) || create && c.type() == null)
            throw invalid("type");
        if (create && c.status() != null || !create && c.name() == null && c.description() == null && c.status() == null && c.type() == null || c.status() != null && !Set.of("ACTIVE", "INACTIVE").contains(c.status()))
            throw invalid("status");
    }

}
