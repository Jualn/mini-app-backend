package cn.jualn.miniapp.module.person.service.facts;

import cn.jualn.miniapp.module.person.model.PersonFactPage;
import cn.jualn.miniapp.module.person.model.PersonScopeGrant.Action;
import cn.jualn.miniapp.module.person.model.PersonScopeGrant.Domain;
import cn.jualn.miniapp.module.person.model.PersonSummary;
import static cn.jualn.miniapp.module.person.service.facts.FactCommandEvidence.text;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.page;

import org.springframework.transaction.annotation.Isolation;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.person.mapper.PersonMapper;

import java.util.List;
import java.util.Set;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static cn.jualn.miniapp.module.person.PersonProblems.denied;
import static cn.jualn.miniapp.module.person.PersonProblems.invalid;
import static cn.jualn.miniapp.module.person.PersonProblems.unavailable;

/** Scoped staff directory and permitted identity disambiguation. */
@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.REPEATABLE_READ)
public class PersonFactDirectory {
    private final cn.jualn.miniapp.module.person.service.profile.ManagedPersonAccess profileAccess;
    private final PersonMapper mapper;
    private final cn.jualn.miniapp.module.person.mapper.ManagedPersonMapper managed;
    private final PersonFactReaders readers;
    private final PersonFactAccess access;

    public PersonFactPage<PersonSummary> persons(long actor, int page, int size, String organizationId) {
        return persons(actor, page, size, organizationId, null, null);
    }

    public PersonFactPage<PersonSummary> persons(long actor, int page, int size, String organizationId, String name, String status) {
        page(page, size);
        if (name != null) text(name, 100, "q", false);
        if (status != null && !Set.of("ACTIVE", "ARCHIVED").contains(status)) throw invalid("status");
        var c = readers.open(actor);
        access.capability(actor, Domain.IDENTITY, false, c.evaluatedAt());
        access.capability(actor, Domain.ORGANIZATION, false, c.evaluatedAt());
        for (var d : List.of(Domain.IDENTITY, Domain.ORGANIZATION)) {
            var plan = readers.plan(actor, d, Action.READ, organizationId, c);
            queryReady(plan);
        }
        var q = readers.query(actor, List.of(new PersonMapper.Check("IDENTITY", "READ"), new PersonMapper.Check("ORGANIZATION", "READ")), c.evaluatedAt(), null, organizationId, size, (long) (page - 1) * size);
        q = q.withFilters(name == null ? null : name.strip(), status);
        var items = mapper.personPage(q).stream().map(s -> {
            boolean fieldReadable = true;
            try {
                profileAccess.field(actor, s.personId(), organizationId, false, c.evaluatedAt());
            } catch (ContractProblemException e) {
                if (e.getStatus() != HttpStatus.NOT_FOUND && e.getStatus() != HttpStatus.FORBIDDEN) throw e;
                fieldReadable = false;
            }
            var registration = fieldReadable ? managed.registration(s.personId()) : null;
            String disambiguation = registration != null && "SET".equals(registration.getLastAction()) ? registration.getMajorClass() : null;
            return new PersonSummary(s.personId(), s.realName(), s.status(), s.identityVerification(), s.membershipVerification(), disambiguation);
        }).toList();
        return new PersonFactPage<>(items, page, size, mapper.personCount(q));
    }

    private void queryReady(PersonFactReaders.QueryResult result) {
        if ("DENIED".equals(result.decision())) throw denied();
        if (!"READY".equals(result.decision())) throw unavailable();
    }

}
