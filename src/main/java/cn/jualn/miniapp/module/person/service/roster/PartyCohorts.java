package cn.jualn.miniapp.module.person.service.roster;

import cn.jualn.miniapp.module.person.api.PersonCohort;
import cn.jualn.miniapp.module.person.mapper.PersonMapper;
import cn.jualn.miniapp.module.person.mapper.PersonMapper.Cohort;
import cn.jualn.miniapp.module.person.service.access.PersonAuthorityGate;
import cn.jualn.miniapp.module.person.service.facts.PersonCatalog;
import cn.jualn.miniapp.module.person.service.facts.PersonFactReaders;
import cn.jualn.miniapp.module.person.service.profile.ManagedPersonService;
import cn.jualn.miniapp.module.person.service.support.PersonPrivateData;
import cn.jualn.miniapp.module.person.service.support.PersonnelValues;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import static cn.jualn.miniapp.module.person.PersonProblems.*;

@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.REPEATABLE_READ)
public class PartyCohorts {
    private final PersonMapper mapper;
    private final PersonFactReaders readers;
    private final RosterAccess access;
    private final PersonCatalog catalog;
    private final PersonPrivateData secrets;

    public record Create(String stageId, int number, LocalDate startsOn) {}
    public record Page(List<PersonCohort> items, int page, int pageSize, long totalItems) {}

    public Page list(long actor, String org, String stage, int page, int size) {
        PersonnelValues.page(page, size);
        var at = readers.open(actor).evaluatedAt();
        access.capabilities(actor, false, at);
        if (!access.allows(actor, org, "READ", at) && !access.allows(actor, org, "ADD", at)
                && !access.allows(actor, org, "MAINTAIN_PROFILE", at)) throw denied();
        if (stage != null && !catalog.confirmed(stage)) throw invalid("stageId");
        var filter = new PersonMapper.CohortFilter(org, stage, size, (page - 1L) * size);
        return new Page(mapper.cohorts(filter).stream().map(PartyCohorts::cohort).toList(),
                page, size, mapper.cohortCount(filter));
    }

    public PersonCohort create(long actor, String org, Create request, String key) {
        PersonnelValues.key(key);
        if (request == null || request.number() < 1 || !catalog.confirmed(request.stageId())) throw invalid("body");
        var context = readers.open(PersonAuthorityGate.Access.EXCLUSIVE, actor);
        access.requireOperation(actor, org, "MAINTAIN_PROFILE", context.evaluatedAt());
        ManagedPersonService.recheckBeforeCommit(() ->
                access.requireOperation(actor, org, "MAINTAIN_PROFILE", readers.beginFinalCheck(context)));
        var digest = secrets.digest("party-cohort", key);
        var prior = mapper.cohortReceipt(org, actor, digest);
        if (prior != null) {
            if (prior.number() != request.number() || !prior.stageId().equals(request.stageId())
                    || !Objects.equals(prior.startsOn(), request.startsOn()))
                throw problem(HttpStatus.CONFLICT, "person-idempotency-conflict");
            return cohort(prior);
        }
        var row = new Cohort(PersonnelValues.id(), org, request.stageId(), request.number(), request.startsOn());
        try {
            PersonnelValues.one(mapper.insertCohort(row, actor, digest, context.evaluatedAt()));
        } catch (DuplicateKeyException duplicate) {
            throw problem(HttpStatus.CONFLICT, "party-personnel-conflict");
        }
        return cohort(row);
    }

    private static PersonCohort cohort(Cohort row) {
        return new PersonCohort(row.cohortId(), row.organizationId(), row.stageId(), row.number(), row.startsOn());
    }
}
