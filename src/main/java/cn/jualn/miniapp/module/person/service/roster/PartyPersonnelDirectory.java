package cn.jualn.miniapp.module.person.service.roster;

import cn.jualn.miniapp.module.authorization.model.RbacModels.Source;
import cn.jualn.miniapp.module.authorization.service.access.TransactionalAuthorization;
import cn.jualn.miniapp.module.person.api.PersonCohort;
import cn.jualn.miniapp.module.person.entity.ManagedPersonRows.Identifier;
import cn.jualn.miniapp.module.person.entity.PersonRows.PartyMember;
import cn.jualn.miniapp.module.person.mapper.ManagedPersonMapper;
import cn.jualn.miniapp.module.person.mapper.PartyMemberPageMapper;
import cn.jualn.miniapp.module.person.mapper.PersonMapper;
import cn.jualn.miniapp.module.person.service.facts.PersonFactReaders;
import cn.jualn.miniapp.module.person.service.facts.PersonReadContext;
import cn.jualn.miniapp.module.person.service.profile.ManagedPersonIdentifierService;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import static cn.jualn.miniapp.module.person.PersonProblems.denied;
import static cn.jualn.miniapp.module.person.PersonProblems.invalid;
import static cn.jualn.miniapp.module.person.PersonProblems.missing;
import static cn.jualn.miniapp.module.person.PersonProblems.unavailable;
import static cn.jualn.miniapp.module.person.service.facts.PersonCatalog.PARTY_ORGANIZATION_TYPES;
import static cn.jualn.miniapp.module.person.service.support.PersonnelValues.page;

@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.REPEATABLE_READ)
public class PartyPersonnelDirectory {

    private final PartyPersonnelCorrections corrections;
    private final PersonFactReaders readers;
    private final PersonMapper mapper;
    private final RosterAccess access;
    private final TransactionalAuthorization authorization;
    private final ManagedPersonMapper persons;
    private final ManagedPersonIdentifierService identifiers;
    private final cn.jualn.miniapp.module.person.mapper.PersonnelAccountMapper accountCandidates;

    private final PartyMemberPageMapper pageMapper;

    public record Organization(String organizationId, String name, String type, List<String> allowedOperations) {
    }

    public record OrganizationPage(List<Organization> items, int page, int pageSize, long totalItems,
                                   long authorizedOrganizationCount, Instant evaluatedAt) {
    }

    public record StageExperience(String experienceId, String stageId, PersonCohort cohort,
                                  java.time.LocalDate effectiveOn, java.time.LocalDate endedBefore) {}

    public record Member(String personId, String membershipId, String organizationId, String realName,
                         String studentNumberMasked, String studentNumber, String majorClass, String stageId,
                         Integer admissionYear, PersonCohort cohort, java.time.LocalDate stageEffectiveOn,
                         List<StageExperience> stageHistory,
                         List<String> editableFields, boolean canRemove, boolean canAddAffiliation, List<String> allowedOperations) {
    }

    public record MemberPage(List<Member> items, int page, int pageSize, long totalItems, Instant evaluatedAt) {
    }

    public cn.jualn.miniapp.module.person.model.PersonnelQueryModels.Page<cn.jualn.miniapp.module.person.model.PersonnelAccounts.AccountOption> accounts(
            long actor,String organization,String person,String q,int pageNumber,int pageSize) {
        page(pageNumber,pageSize);
        q=cn.jualn.miniapp.module.person.service.support.PersonnelValues.text(q,100,"q");
        var c=readers.open(actor); access.requireBinding(actor,organization,person,c.evaluatedAt());
        return new cn.jualn.miniapp.module.person.model.PersonnelQueryModels.Page<>(
                accountCandidates.accounts(q,person,actor,(long)(pageNumber-1)*pageSize,pageSize),pageNumber,pageSize,
                accountCandidates.accountCount(q,person,actor),c.evaluatedAt().toInstant(ZoneOffset.UTC));
    }

    public MemberPage members(long actor, String organization, int pageNumber, int pageSize, String search) {
        return members(actor, organization, pageNumber, pageSize, search, null, null, null);
    }

    public MemberPage members(long actor, String organization, int pageNumber, int pageSize, String search,
                              String stage, String cohort, Integer year) {
        page(pageNumber, pageSize);
        if (stage != null) corrections.validateStage(stage);
        if (cohort != null && cohort.isBlank()) throw invalid("cohortId");
        if (year != null && (year < 1000 || year > 9999)) throw invalid("admissionYear");
        if (search != null && (search.isBlank() || search.codePointCount(0, search.length()) > 100)) throw invalid("q");
        var context = memberContext(actor, organization);
        var at = context.evaluatedAt();
        var query = new PersonMapper.PartyMembers(organization, at, search == null ? null : search.strip(),
                search == null ? null : matchingPerson(search), null, pageSize, (long) (pageNumber - 1) * pageSize, stage, cohort, year);
        long total = mapper.partyMemberCount(query);
        var items = listedMembers(actor, organization, mapper.partyMembers(query), context);
        return new MemberPage(items, pageNumber, pageSize, total, at.toInstant(ZoneOffset.UTC));
    }

    private List<Member> listedMembers(long actor, String organization, List<PartyMember> rows, PersonReadContext context) {
        if (rows.isEmpty()) return List.of();
        var ids = rows.stream().map(PartyMember::personId).toList();
        var facts = pageMapper.facts(ids, actor, organization).stream()
                .collect(Collectors.toMap(PartyMemberPageMapper.Facts::personId, Function.identity()));
        var numbers = pageMapper.activeRosterIdentifiers(ids, identifiers.rosterNamespace()).stream()
                .collect(Collectors.toMap(Identifier::getPersonId, Function.identity()));
        var at = context.evaluatedAt();
        boolean hasNonSelf = facts.values().stream().anyMatch(f -> !f.everBoundToActor());
        var operations = hasNonSelf ? access.operations(actor, organization, at) : List.<String>of();
        boolean addElsewhere = hasNonSelf && access.canAddToAnotherOrganization(actor, organization, at);

        return rows.stream().map(row -> {
            var f = facts.get(row.personId());
            if (f == null || !organization.equals(row.organizationId())) throw unavailable();
            var identity = readers.identity(row.personId(), context);
            var stage = "ACTIVE".equals(identity.status()) ? identity.stageId() : null;
            boolean hasCurrent = stage != null && stage.equals(f.experienceStage());
            var cohort = hasCurrent && f.cohortId() != null ? new PersonCohort(f.cohortId(), organization,
                    f.cohortStage(), f.cohortNumber(), f.cohortStartsOn()) : null;
            var number = numbers.get(row.personId());
            boolean verified = number != null && "VERIFIED".equals(number.getVerification());
            return new Member(row.personId(), row.membershipId(), organization, row.realName(),
                    verified ? number.getValueMasked() : null, verified ? identifiers.rosterValue(number) : null,
                    f.majorClass(), stage, f.admissionYear(), cohort, hasCurrent ? f.effectiveOn() : null, null,
                    corrections.editableForList(actor, organization, f, operations.contains("MAINTAIN_PROFILE"),
                            number != null, identity, context),
                    !f.everBoundToActor() && operations.contains("REMOVE"), !f.everBoundToActor() && addElsewhere,
                    f.everBoundToActor() ? List.of("READ") : operations);
        }).toList();
    }

    public Member member(long actor, String organization, String person) {
        var context = memberContext(actor, organization);
        var rows = mapper.partyMembers(new PersonMapper.PartyMembers(organization, context.evaluatedAt(),
                null, null, person, 1, 0));
        if (rows.isEmpty()) throw missing();
        return memberDetail(actor, rows.get(0), context);
    }

    private PersonReadContext memberContext(long actor, String organization) {
        var context = readers.open(actor);
        var at = context.evaluatedAt();
        access.requireOrganization(actor, organization, false, at);
        if (mapper.corruptOrganizationMembers(new PersonMapper.OrganizationMembers(organization, at, 1, 0)) != 0)
            throw unavailable();
        return context;
    }

    public List<Integer> memberAdmissionYears(long actor, String organization) {
        var context = memberContext(actor, organization);
        return mapper.partyMemberAdmissionYears(organization, context.evaluatedAt());
    }

    private String matchingPerson(String search) {
        try {
            return identifiers.rosterPerson(search);
        } catch (cn.jualn.miniapp.common.exception.ContractProblemException e) {
            if ("/problems/person-identifier-conflict".equals(e.getType())) return null;
            throw e;
        }
    }

    private Member memberDetail(long actor, PartyMember row, PersonReadContext context) {
        var registration = persons.registration(row.personId());
        var identity = readers.identity(row.personId(), context);
        var number = persons.identifiers(row.personId()).stream().filter(identifier ->
                identifiers.rosterNamespace().equals(identifier.getNamespace()) && "ACTIVE".equals(identifier.getStatus())
                        && "VERIFIED".equals(identifier.getVerification())).findFirst().orElse(null);
        var history = mapper.experiences(row.personId()).stream().map(x -> {
            var cohort = x.cohortId() == null ? null : mapper.cohort(x.cohortId());
            return new StageExperience(x.id(), x.stageId(),
                    cohort != null && row.organizationId().equals(cohort.organizationId()) ? cohort.fact() : null,
                    x.effectiveOn(), x.endedBefore());
        }).toList();
        var current = history.stream().filter(x -> x.endedBefore() == null && "ACTIVE".equals(identity.status())
                && x.stageId().equals(identity.stageId())).findFirst().orElse(null);
        return new Member(row.personId(), row.membershipId(), row.organizationId(), row.realName(),
                number == null ? null : number.getValueMasked(), number == null ? null : identifiers.rosterValue(number),
                registration == null ? null : registration.getMajorClass(),
                "ACTIVE".equals(identity.status()) ? identity.stageId() : null,
                mapper.admissionYear(row.personId()), current == null ? null : current.cohort(),
                current == null ? null : current.effectiveOn(), identity.outcome() == PersonFactReaders.Outcome.KNOWN
                        && access.allows(actor, row.organizationId(), "READ", context.evaluatedAt()) ? history : null,
                corrections.editable(actor, row.organizationId(), row.personId(), context), !persons.everBound(row.personId(), actor) && access.allows(actor,row.organizationId(),"REMOVE",context.evaluatedAt()),
                access.canAddElsewhere(actor,row.organizationId(),row.personId(),context.evaluatedAt()),
                persons.everBound(row.personId(),actor) ? List.of("READ") : access.operations(actor,row.organizationId(),context.evaluatedAt()));
    }

    public OrganizationPage organizations(long actor, int pageNumber, int pageSize, String type, String search) {
        page(pageNumber, pageSize);
        if (type != null && !PARTY_ORGANIZATION_TYPES.contains(type)) throw invalid("type");
        if (search != null && (search.isBlank() || search.codePointCount(0, search.length()) > 100)) throw invalid("q");

        var context = readers.open(actor);
        var at = context.evaluatedAt();
        access.capabilities(actor, false, at);
        var decision = authorization.current(actor, at);
        if (decision.source() != Source.ASSIGNMENT || !decision.accountEligible()) throw denied();

        boolean platform = RosterAccess.platform(decision);
        var organizationIds = RosterAccess.organizationIds(decision);
        if (!platform && organizationIds.isEmpty()) throw denied();

        var query = new PersonMapper.PartyOrganizations(platform, organizationIds, PARTY_ORGANIZATION_TYPES,
                type, search == null ? null : search.strip(), pageSize, (long) (pageNumber - 1) * pageSize);
        long total = mapper.partyOrganizationCount(query);
        long authorized = type == null && search == null ? total
                : mapper.partyOrganizationCount(new PersonMapper.PartyOrganizations(
                platform, organizationIds, PARTY_ORGANIZATION_TYPES, null, null, pageSize, 0));
        var items = mapper.partyOrganizations(query).stream()
                .map(row -> new Organization(row.getId(), row.getName(), row.getType(), access.operations(actor,row.getId(),at))).toList();

        return new OrganizationPage(items, pageNumber, pageSize, total, authorized, at.toInstant(ZoneOffset.UTC));
    }

}
