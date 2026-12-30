package cn.jualn.miniapp.module.person.service.access;

import cn.jualn.miniapp.module.person.api.AccountBinding;
import cn.jualn.miniapp.module.person.api.DeliveryBinding;
import cn.jualn.miniapp.module.person.api.HistoricalMemberOption;
import cn.jualn.miniapp.module.person.api.MemberBinding;
import cn.jualn.miniapp.module.person.api.OrganizationFact;
import cn.jualn.miniapp.module.person.api.PersonBusinessScope;
import cn.jualn.miniapp.module.person.api.PersonLifecycle;
import cn.jualn.miniapp.module.person.api.PersonResolutionReason;
import cn.jualn.miniapp.module.person.api.RegisteredMember;
import cn.jualn.miniapp.module.person.model.Verification;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.person.api.PersonCohort;
import cn.jualn.miniapp.module.person.entity.ManagedPersonRows;
import cn.jualn.miniapp.module.person.entity.PersonRows;
import cn.jualn.miniapp.module.person.mapper.ManagedPersonMapper;
import cn.jualn.miniapp.module.person.service.binding.PersonBindingTrust;
import cn.jualn.miniapp.module.person.service.facts.PersonProjection;
import cn.jualn.miniapp.module.person.service.facts.PersonCatalog;
import cn.jualn.miniapp.module.person.mapper.PersonBusinessMapper;
import cn.jualn.miniapp.module.person.mapper.PersonMapper;
import cn.jualn.miniapp.module.person.service.support.PersonnelValues;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.Objects;

import static cn.jualn.miniapp.module.person.PersonProblems.unavailable;
import static cn.jualn.miniapp.module.person.PersonProblems.missing;
import static cn.jualn.miniapp.module.person.PersonProblems.conflict;

/**
 * Person-owned targets and cycle evidence. No authorization/session cache and no role inference.
 * Caller owns the common gate -> RBAC mutex -> ordered subjects transaction for writes.
 */
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class PersonBusinessScopes {

    private final PersonBusinessMapper mapper;
    private final PersonMapper facts;
    private final ManagedPersonMapper managed;
    private final PersonCatalog catalog;

    private static void requireTrustedBinding(ManagedPersonRows.Binding binding) {
        // Public projections use generic denial; each business owner retains its own protocol.
        if (!PersonBindingTrust.trusted(binding)) throw cn.jualn.miniapp.module.person.PersonProblems.denied();
    }

    public long lock(boolean write) {
        return write ? facts.gateExclusive() : facts.gateShared();
    }

    /**
     * Person-owned database time in the caller's existing transaction.
     */
    public LocalDateTime now() {
        return facts.now();
    }

    /**
     * Current Person lifecycle and binding; caller must already hold the common Person gate.
     */
    public DeliveryBinding deliveryBinding(String personId) {
        var profile = managed.profile(personId);
        if (profile == null) return null;
        return deliveryBinding(profile, managed.personBinding(personId));
    }

    public Map<String, DeliveryBinding> deliveryBindings(List<String> persons) {
        var result = new HashMap<String, DeliveryBinding>();
        for (int i = 0; i < persons.size(); i += 100) {
            var window = persons.subList(i, Math.min(i + 100, persons.size()));
            var bindings = mapper.personBindings(window).stream()
                    .collect(Collectors.toMap(ManagedPersonRows.Binding::getPersonId, Function.identity()));
            for (var profile : mapper.recipientProfiles(window))
                result.put(profile.getId(), deliveryBinding(profile, bindings.get(profile.getId())));
        }
        return result;
    }

    private DeliveryBinding deliveryBinding(ManagedPersonRows.Profile profile, ManagedPersonRows.Binding binding) {
        if (binding != null && !PersonBindingTrust.trusted(binding))
            return new DeliveryBinding("VERIFICATION_REQUIRED", null, null);
        return new DeliveryBinding(profile.getStatus(), binding == null ? null : binding.getUserId(),
                binding == null ? null : binding.getId());
    }

    public Map<Long, String> trustedBoundPersons(List<Long> users) {
        var result = new HashMap<Long, String>();
        var ids = users.stream().distinct().toList();
        for (int start = 0; start < ids.size(); start += 100) {
            var window = ids.subList(start, Math.min(start + 100, ids.size()));
            for (var binding : mapper.recipientBindings(window)) {
                if (PersonBindingTrust.trusted(binding)) result.put(binding.getUserId(), binding.getPersonId());
            }
        }
        return result;
    }

    public String trustedBoundPerson(long userId) {
        var binding = managed.accountBinding(userId);
        return PersonBindingTrust.trusted(binding) ? binding.getPersonId() : null;
    }

    /** Bounded counterpart to trustedBoundPerson + lifecycle. Missing proof is not an active person. */
    public Map<Long, String> trustedActivePersons(List<Long> users) {
        if (users.isEmpty()) return Map.of();
        if (users.size() > 100) throw new IllegalArgumentException("Too many recipient accounts");
        var bindings = mapper.recipientBindings(users).stream().filter(PersonBindingTrust::trusted).toList();
        if (bindings.isEmpty()) return Map.of();
        var persons = bindings.stream().map(ManagedPersonRows.Binding::getPersonId).distinct().toList();
        if (persons.stream().anyMatch(id -> id == null || id.isBlank() || id.length() > 128)) throw unavailable();
        var profiles = mapper.recipientProfiles(persons).stream()
                .collect(Collectors.toMap(ManagedPersonRows.Profile::getId, Function.identity()));
        Map<Long, String> active = new HashMap<>();
        for (var binding : bindings) {
            var profile = profiles.get(binding.getPersonId());
            if (profile == null) throw unavailable();
            if ("ARCHIVED".equals(profile.getStatus())) continue;
            if (!"ACTIVE".equals(profile.getStatus()) || active.put(binding.getUserId(), profile.getId()) != null)
                throw unavailable();
        }
        return Map.copyOf(active);
    }

    /** Batch equivalent of cycle for one exact organization. Unknown evidence must fail the batch. */
    public Set<String> verifiedCurrentMembers(String organization, List<String> persons, LocalDateTime at) {
        if (persons.isEmpty()) return Set.of();
        if (persons.size() > 100) throw new IllegalArgumentException("Too many recipient persons");
        requireOrganization(organization);
        // corruptFacts includes the same head/event/revision check as corruptPerson for every person.
        if (facts.corruptSource() != 0 || facts.corruptFacts() != 0) throw unavailable();
        return Set.copyOf(verifiedCycles(organization, persons, at, false).keySet());
    }

    private Map<String, String> verifiedCycles(String organization, List<String> persons, LocalDateTime at,
                                               boolean strictRoster) {
        return verifiedCycles(organization, persons, at, strictRoster, null);
    }

    private Map<String, String> verifiedCycles(String organization, List<String> persons, LocalDateTime at,
                                               boolean strictRoster, Map<String, String> stages) {
        var heads = mapper.recipientHeads(persons).stream()
                .collect(Collectors.toMap(PersonRows.Head::getPersonId, Function.identity()));
        var locals = mapper.recipientLocalFacts(persons, organization).stream()
                .collect(Collectors.toMap(PersonRows.LocalMembership::getPersonId, Function.identity()));
        var memberships = mapper.recipientMemberships(persons, organization).stream()
                .collect(Collectors.groupingBy(PersonRows.Membership::getPersonId));
        var present = new HashMap<String, String>();
        for (String person : persons) {
            var fact = PersonProjection.localMembership(person, organization, heads.get(person), locals.get(person),
                    memberships.getOrDefault(person, List.of()), at);
            if (fact.verification() != Verification.VERIFIED) throw memberFactsUnavailable(strictRoster);
            if ("PRESENT".equals(fact.presence()) && fact.membershipId() != null) {
                present.put(person, fact.membershipId());
                if (stages != null) {
                    try {
                        String stage = verifiedStage(heads.get(person), at);
                        if (stage != null && catalog.confirmed(stage)) stages.put(person, stage);
                    } catch (ContractProblemException unavailableStage) {
                        if (unavailableStage.getStatus() != HttpStatus.SERVICE_UNAVAILABLE) throw unavailableStage;
                    }
                }
            }
        }
        return present;
    }

    public String boundPerson(long userId) {
        var binding = managed.accountBinding(userId);
        if (binding != null) requireTrustedBinding(binding);
        return binding == null ? null : binding.getPersonId();
    }

    public AccountBinding currentAccountBinding(long userId) {
        var binding = managed.accountBinding(userId);
        if (binding != null) requireTrustedBinding(binding);
        return binding == null ? null : new AccountBinding(binding.getPersonId(), binding.getId());
    }

    public PersonLifecycle lifecycle(String personId) {
        var profile = managed.profile(personId);
        return profile == null ? null : new PersonLifecycle(profile.getStatus());
    }

    public Map<String, String> personNames(List<String> personIds) {
        var names = new HashMap<String, String>();
        for (int start = 0; start < personIds.size(); start += 250) {
            var window = personIds.subList(start, Math.min(start + 250, personIds.size()));
            for (var row : managed.personNames(window)) names.put(row.id(), row.name());
        }
        return names;
    }

    public String personName(String personId) {
        var profile = managed.profile(personId);
        return profile == null ? null : profile.getRealName();
    }

    public Map<String, Integer> admissionYears(List<String> persons) {
        var result = new HashMap<String, Integer>();
        for (int i = 0; i < persons.size(); i += 100) {
            var window = persons.subList(i, Math.min(i + 100, persons.size()));
            for (var row : mapper.admissionYears(window)) result.put(row.personId(), row.year());
        }
        return result;
    }

    public Integer admissionYear(String person) { return facts.admissionYear(person); }

    public String currentCohort(String person) {
        var stage = developmentStage(person,now());
        return facts.experiences(person).stream().filter(row -> row.endedBefore()==null && row.stageId().equals(stage))
                .map(PersonMapper.Experience::cohortId).filter(java.util.Objects::nonNull).findFirst().orElse(null);
    }

    /** Cohorts in existing stage/number order, within the caller's Person snapshot. */
    public List<PersonCohort> organizationCohorts(String organizationId) {
        return facts.cohorts(new PersonMapper.CohortFilter(organizationId, null, Integer.MAX_VALUE, 0))
                .stream().map(PersonMapper.Cohort::fact).toList();
    }

    /** A cohort fact, or null when it does not exist; authorization stays with the caller. */
    public PersonCohort cohort(String cohortId) {
        var cohort = facts.cohort(cohortId);
        return cohort == null ? null : cohort.fact();
    }

    public String registeredClass(String personId) {
        var registration = managed.registration(personId);
        return registration == null ? null : registration.getMajorClass();
    }

    public boolean historicallyBound(String personId, long userId) {
        return managed.everBound(personId, userId);
    }

    public long epoch() {
        return facts.currentEpoch();
    }

    public void advance(long expected) {
        if (facts.advanceEpoch(expected) != 1) throw unavailable();
    }

    public List<String> organizations() {
        return mapper.activeOrganizations();
    }

    public List<String> allOrganizations() {
        return mapper.allOrganizations();
    }

    public void requireRoster(String organization, LocalDateTime at) {
        requireOrganization(organization);
        var roster = mapper.completeness(organization);

        // Only distinguish a known state after validating its evidence. Do not classify persistence or
        // transport exceptions as a roster problem, or turn an unavailable proof into a valid empty roster.
        if (roster == null || roster.getRevision() == 0 && "UNCONFIRMED".equals(roster.getStatus()))
            throw strictRosterUnavailable(PersonResolutionReason.ROSTER_UNCONFIRMED);
        if (!organization.equals(roster.getOrganizationId()) || roster.getStatus() == null
                || !hasCompletenessEvidence(roster))
            throw strictRosterUnavailable(PersonResolutionReason.ROSTER_EVIDENCE_INVALID);

        switch (roster.getStatus()) {
            case "UNCONFIRMED" -> throw strictRosterUnavailable(PersonResolutionReason.ROSTER_UNCONFIRMED);
            case "REVOKED" -> throw strictRosterUnavailable(PersonResolutionReason.ROSTER_REVOKED);
            case "INVALIDATED" -> throw strictRosterUnavailable(PersonResolutionReason.ROSTER_CHANGED);
            case "COMPLETE" -> {
                if (!membershipVersion(organization, at).equals(roster.getConfirmedMembershipVersion()))
                    throw strictRosterUnavailable(PersonResolutionReason.ROSTER_CHANGED);
            }
            default -> throw strictRosterUnavailable(PersonResolutionReason.ROSTER_EVIDENCE_INVALID);
        }
        registeredRoster(organization, at, true);
    }

    private static ContractProblemException strictRosterUnavailable(PersonResolutionReason reason) {
        var problem = unavailable();
        problem.initCause(reason.evidenceCause());
        return problem;
    }

    private static ContractProblemException memberFactsUnavailable(boolean strictRoster) {
        return strictRoster ? strictRosterUnavailable(PersonResolutionReason.MEMBER_FACTS_UNAVAILABLE) : unavailable();
    }

    public record BusinessMember(String personId, String stageId) {}

    /**
     * Bounded exact-organization keyset; explicit IDs are preselected under the organization,
     * so absent IDs never cause arbitrary directory lookups. Caller holds the shared Person
     * gate and has verified the organization and directory evidence once in this snapshot.
     */
    public List<BusinessMember> registeredBusinessMemberWindow(String organization, LocalDateTime at,
                                                               String after, List<String> selectedIds, int limit) {
        if (limit < 1 || limit > 100 || selectedIds.size() > 100)
            throw new IllegalArgumentException("Bounded business member window required");
        var rows = mapper.currentMemberWindow(organization, at, after, selectedIds, limit);
        if (rows.isEmpty()) return List.of();
        var ids = rows.stream().map(RegisteredMember::personId).toList();
        if (new java.util.HashSet<>(ids).size() != ids.size() || ids.size() > limit) throw memberFactsUnavailable(false);
        var stages = new HashMap<String, String>();
        var cycles = verifiedCycles(organization, ids, at, false, stages);
        for (var row : rows) if (!row.membershipId().equals(cycles.get(row.personId())))
            throw memberFactsUnavailable(false);
        return ids.stream().map(id -> new BusinessMember(id, stages.get(id))).toList();
    }

    public List<RegisteredMember> registeredRoster(String organization, LocalDateTime at) {
        return registeredRoster(organization, at, false);
    }

    private List<RegisteredMember> registeredRoster(String organization, LocalDateTime at, boolean strictRoster) {
        requireOrganization(organization);
        var members = mapper.currentMembers(organization, at);
        if (members.isEmpty()) return members;
        if (facts.corruptSource() != 0 || facts.corruptFacts() != 0) throw memberFactsUnavailable(strictRoster);
        for (int start = 0; start < members.size(); start += 100) {
            var window = members.subList(start, Math.min(start + 100, members.size()));
            var cycles = verifiedCycles(organization, window.stream().map(RegisteredMember::personId).toList(), at, strictRoster);
            for (var member : window)
                if (!member.membershipId().equals(cycles.get(member.personId()))) throw memberFactsUnavailable(strictRoster);
        }
        return members;
    }

    public List<HistoricalMemberOption> importMembers(String organization, LocalDateTime from, LocalDateTime until) {
        if (facts.organization(organization) == null) throw missing();
        verifyDirectoryFacts();
        return mapper.importMembers(organization, from, until);
    }

    public List<String> historicalMembers(String organization, LocalDateTime from, LocalDateTime until) {
        if (facts.organization(organization) == null) throw missing();
        verifyDirectoryFacts();
        return mapper.historicalMembers(organization, from, until);
    }

    /** Display-only current class label for already authorized people. Never resolve arbitrary directory records. */
    public Map<String,String> currentMemberIdentityHints(String organization,List<String> persons,LocalDateTime at) {
        if (persons.isEmpty()) return Map.of();
        if (persons.size()>100) throw new IllegalArgumentException("Too many member labels");
        lock(false);
        Set<String> present;
        try {
            present=verifiedCurrentMembers(organization,persons.stream().distinct().toList(),at);
        } catch (ContractProblemException failure) {
            if(failure.getStatus()==HttpStatus.SERVICE_UNAVAILABLE||failure.getStatus()==HttpStatus.NOT_FOUND) return Map.of();
            throw failure;
        }
        if(present.isEmpty()) return Map.of();
        var result=new HashMap<String,String>();
        for(var row:mapper.registeredMemberHints(organization,at,present.stream().sorted().toList())) {
            if(present.contains(row.personId())&&row.majorClass()!=null&&!row.majorClass().isBlank())
                result.put(row.personId(),row.majorClass());
        }
        return result;
    }

    /** Page the exact organization's positive current memberships, then verify rather than silently omit facts. */
    public List<HistoricalMemberOption> registeredMemberOptions(String organization, LocalDateTime at, String keyword,
                                                               int offset, int limit) {
        requireOrganization(organization);
        if (limit < 1 || limit > 101) throw new IllegalArgumentException("Invalid member page window");
        verifyDirectoryFacts();
        var rows = mapper.registeredMemberOptions(organization, at, keyword, offset, limit);
        for (int start = 0; start < rows.size(); start += 100) {
            var window = rows.subList(start, Math.min(start + 100, rows.size())).stream()
                    .map(HistoricalMemberOption::personId).toList();
            if (!verifiedCurrentMembers(organization, window, at).containsAll(window)) throw memberFactsUnavailable(false);
        }
        return rows;
    }

    public List<HistoricalMemberOption> historicalMemberOptions(String organization, LocalDateTime from,
                                                               LocalDateTime until, long excludeUser, String keyword,
                                                               int offset, int limit) {
        if (facts.organization(organization) == null) throw missing();
        verifyDirectoryFacts();
        return mapper.historicalMemberOptions(organization, from, until, excludeUser, keyword, offset, limit);
    }

    public String serviceImportPersonByNameAndClass(String name, String majorClass) {
        var matches = mapper.serviceImportPeopleByNameAndClass(name, majorClass);
        return matches.size() == 1 ? matches.get(0) : null;
    }

    public void requireCompletenessEvidence(PersonRows.RosterCompleteness row) {
        if (row == null || row.getRevision() == 0 && "UNCONFIRMED".equals(row.getStatus())) return;
        if (!hasCompletenessEvidence(row)) throw unavailable();
    }

    public boolean hasCompletenessEvidence(PersonRows.RosterCompleteness row) {
        if (row == null || row.getLastChangeId() == null || row.getConfirmedMembershipVersion() == null
                || row.getSourceReference() == null || row.getConfirmedAt() == null || row.getConfirmedBy() == null)
            return false;
        var event = facts.event(row.getLastChangeId());
        if (event == null || !"ROSTER_COMPLETE".equals(event.getAggregateType())
                || !row.getOrganizationId().equals(event.getAggregateId()) || event.getAggregateVersion() != row.getRevision())
            return false;
        final com.fasterxml.jackson.databind.JsonNode value;
        try {
            value = PersonnelValues.tree(event.getAfterJson());
        } catch (cn.jualn.miniapp.common.exception.ContractProblemException failure) {
            return false;
        }
        return row.getStatus().equals(value.path("status").asText())
                && row.getConfirmedMembershipVersion().equals(value.path("confirmedMembershipVersion").asText())
                && Long.toString(row.getConfirmedBy()).equals(value.path("confirmedByUserId").asText())
                && row.getSourceReference().equals(value.path("verificationReference").asText())
                && businessHistoryCount(row) == row.getRevision();
    }

    private long businessHistoryCount(PersonRows.RosterCompleteness row) {
        return mapper.rosterHistoryCount(row.getOrganizationId());
    }

    public String membershipVersion(String organization, LocalDateTime at) {
        String evidence = organization + ":" + mapper.rosterDependencies(organization, at).toString();
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(evidence.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public List<String> rosterMembers(String organization, LocalDateTime at) {
        requireRoster(organization, at);
        return mapper.currentMembers(organization, at).stream().map(RegisteredMember::personId).distinct().sorted().toList();
    }

    public void requireDevelopmentStages(List<String> stages) {
        if (stages.stream().anyMatch(id -> !catalog.confirmed(id))) throw unavailable();
    }

    /** Preserve the owner roster order. Only require stage evidence after the organization filter passes. */
    public List<String> filterRoster(List<String> source, String organization, Set<String> stages, LocalDateTime at) {
        if (source.isEmpty() || organization == null && stages.isEmpty()) return source;
        verifyDirectoryFacts();
        var result = new java.util.ArrayList<String>();
        for (int i = 0; i < source.size(); i += 100) {
            var window = source.subList(i, Math.min(i + 100, source.size()));
            var heads = mapper.recipientHeads(window).stream()
                    .collect(Collectors.toMap(PersonRows.Head::getPersonId, Function.identity()));
            var members = organization == null ? null : positiveMembers(window, organization, heads, at);
            for (var person : window) {
                if (members != null && !members.contains(person)) continue;
                if (!stages.isEmpty()) {
                    var stage = verifiedStage(heads.get(person), at);
                    if (stage == null || !stages.contains(stage)) continue;
                }
                result.add(person);
            }
        }
        return List.copyOf(result);
    }

    private Set<String> positiveMembers(List<String> persons, String organization,
                                        Map<String, PersonRows.Head> heads, LocalDateTime at) {
        var rows = mapper.candidateMemberships(persons);
        var orgs = facts.organizationFacts(rows.stream().map(PersonRows.Membership::getOrganizationId).distinct().toList());
        for (var row : rows) {
            if (!orgs.containsKey(row.getOrganizationId())) throw unavailable();
        }
        var target = orgs.get(organization);
        if (target == null || !"ACTIVE".equals(target.status())) return Set.of();
        var locals = mapper.recipientLocalFacts(persons, organization).stream()
                .collect(Collectors.toMap(PersonRows.LocalMembership::getPersonId, Function.identity()));
        var current = rows.stream().filter(row -> organization.equals(row.getOrganizationId()))
                .collect(Collectors.groupingBy(PersonRows.Membership::getPersonId));
        var members = new java.util.HashSet<String>();
        current.forEach((person, memberships) -> {
            var local = PersonProjection.localMembership(person, organization, heads.get(person), locals.get(person), memberships, at);
            if (local.verification() == Verification.VERIFIED && "PRESENT".equals(local.presence())) members.add(person);
        });
        return members;
    }

    public String developmentStage(String person, LocalDateTime at) {
        if (facts.corruptSource() != 0 || facts.corruptFacts() != 0 || facts.corruptPerson(person) != 0)
            throw unavailable();
        return verifiedStage(facts.head(person), at);
    }

    private String verifiedStage(PersonRows.Head h, LocalDateTime at) {
        if (h == null || !"VERIFIED".equals(h.getIdentityVerification())) throw unavailable();
        if (!"RECORDED".equals(h.getIdentityPresence())) return null;
        if (!"ACTIVE".equals(h.getIdentityStatus()) || h.getIdentityValidFrom().isAfter(at) || (h.getIdentityValidUntil() != null && !h.getIdentityValidUntil().isAfter(at)))
            return null;
        return h.getStageId();
    }

    /**
     * Optional display only; unknown stage evidence does not reject the caller's transaction.
     * Stage filters and eligibility checks must use the strict developmentStage operation.
     */
    public String developmentStageForDisplay(String person, LocalDateTime at) {
        try {
            return developmentStage(person, at);
        } catch (ContractProblemException failure) {
            if (failure.getStatus() != HttpStatus.SERVICE_UNAVAILABLE)
                throw failure;
            return null;
        }
    }

    public Map<String, OrganizationFact> organizationFacts(List<String> ids) {
        return facts.organizationFacts(ids);
    }

    public OrganizationFact organizationFact(String id) {
        var org = facts.organization(id);
        return org == null ? null : new OrganizationFact(org.getId(), org.getName(), org.getStatus());
    }

    public boolean isActivePartyOrganization(String id) {
        if (id == null) return false;
        var org = facts.organization(id);
        return org != null && cn.jualn.miniapp.module.person.service.facts.PersonCatalog.activePartyType(org.getStatus(), org.getType());
    }

    public String organizationName(String id) {
        requireOrganization(id);
        return facts.organization(id).getName();
    }

    /**
     * Positive local evidence only. This list never claims completeness.
     */
    public List<String> positiveOrganizations(String person, LocalDateTime at) {
        if (facts.corruptSource() != 0 || facts.corruptFacts() != 0 || facts.corruptPerson(person) != 0)
            throw unavailable();
        var rows = facts.memberships(person);
        var head = facts.head(person);
        var ids = rows.stream().map(PersonRows.Membership::getOrganizationId).distinct().toList();
        var organizations = facts.organizationFacts(ids);
        var active = ids.stream().filter(id -> {
            var org = organizations.get(id);
            if (org == null) throw unavailable();
            return "ACTIVE".equals(org.status());
        }).toList();
        var locals = new HashMap<String, PersonRows.LocalMembership>();
        for (int start = 0; start < active.size(); start += 100) {
            var window = active.subList(start, Math.min(start + 100, active.size()));
            for (var row : mapper.candidateLocalFacts(List.of(person), window))
                locals.put(row.getOrganizationId(), row);
        }
        var result = new java.util.TreeSet<String>();
        for (var id : active) {
            var local = PersonProjection.localMembership(person, id, head, locals.get(id), rows, at);
            if (local.verification() == Verification.VERIFIED && "PRESENT".equals(local.presence()))
                result.add(id);
        }
        return List.copyOf(result);
    }

    /** Page-local positive organization evidence, including names from the same snapshot.
     * The global corruptFacts proof includes the entire corruptPerson predicate.
     */
    public Map<String, List<OrganizationFact>> positiveOrganizationFacts(List<String> people, LocalDateTime at) {
        if (people.isEmpty()) return Map.of();
        verifyDirectoryFacts();
        var result = new HashMap<String, List<OrganizationFact>>();
        var ids = people.stream().distinct().toList();
        for (int start = 0; start < ids.size(); start += 100) {
            var window = ids.subList(start, Math.min(start + 100, ids.size()));
            var heads = mapper.recipientHeads(window).stream()
                    .collect(Collectors.toMap(PersonRows.Head::getPersonId, Function.identity()));
            var memberships = mapper.candidateMemberships(window).stream()
                    .collect(Collectors.groupingBy(PersonRows.Membership::getPersonId));
            var organizations = facts.organizationFacts(memberships.values().stream().flatMap(List::stream)
                    .map(PersonRows.Membership::getOrganizationId).distinct().toList());
            for (var rows : memberships.values()) for (var row : rows)
                if (!organizations.containsKey(row.getOrganizationId())) throw unavailable();
            var active = organizations.values().stream().filter(o -> "ACTIVE".equals(o.status()))
                    .map(OrganizationFact::organizationId).sorted().toList();
            record Pair(String person, String organization) {}
            var locals = new HashMap<Pair, PersonRows.LocalMembership>();
            for (int i = 0; i < active.size(); i += 100)
                for (var row : mapper.candidateLocalFacts(window, active.subList(i, Math.min(i + 100, active.size()))))
                    locals.put(new Pair(row.getPersonId(), row.getOrganizationId()), row);
            for (var person : window) {
                var rows = memberships.getOrDefault(person, List.of());
                var positive = new java.util.ArrayList<OrganizationFact>();
                for (var organization : rows.stream().map(PersonRows.Membership::getOrganizationId)
                        .distinct().sorted().toList()) {
                    var fact = organizations.get(organization);
                    if (!"ACTIVE".equals(fact.status())) continue;
                    var local = PersonProjection.localMembership(person, organization, heads.get(person),
                            locals.get(new Pair(person, organization)), rows, at);
                    if (local.verification() == Verification.VERIFIED && "PRESENT".equals(local.presence()))
                        positive.add(fact);
                }
                result.put(person, List.copyOf(positive));
            }
        }
        return result;
    }

    /** Optional display failures are handled inside the transaction; strict filters still fail closed. */
    public Map<String, String> developmentStages(List<String> people, LocalDateTime at, boolean required) {
        if (people.isEmpty()) return Map.of();
        if (facts.corruptSource() != 0 || facts.corruptFacts() != 0) {
            if (required) throw unavailable();
            return Map.of();
        }
        var result = new HashMap<String, String>();
        var ids = people.stream().distinct().toList();
        for (int start = 0; start < ids.size(); start += 100) {
            var window = ids.subList(start, Math.min(start + 100, ids.size()));
            var heads = mapper.recipientHeads(window).stream()
                    .collect(Collectors.toMap(PersonRows.Head::getPersonId, Function.identity()));
            for (var person : window) {
                try {
                    var stage = verifiedStage(heads.get(person), at);
                    if (stage != null) result.put(person, stage);
                } catch (ContractProblemException failure) {
                    if (required || failure.getStatus() != HttpStatus.SERVICE_UNAVAILABLE) throw failure;
                }
            }
        }
        return result;
    }

    public List<String> completeMemberships(String person, LocalDateTime now) {
        if (facts.corruptSource() != 0 || facts.corruptFacts() != 0 || facts.corruptPerson(person) != 0)
            throw unavailable();
        var h = facts.head(person);
        if (h == null || !"VERIFIED".equals(h.getMembershipVerification())) throw unavailable();
        var rows = facts.memberships(person);
        var ids = rows.stream().map(PersonRows.Membership::getOrganizationId).distinct().toList();
        var organizations = facts.organizationFacts(ids);
        for (var id : ids) {
            var org = organizations.get(id);
            if (org == null) throw missing();
            if (!"ACTIVE".equals(org.status())) throw conflict();
        }
        return PersonProjection.memberships(person, h, rows, now).currentMemberships().stream().map(m -> m.organizationId()).toList();
    }

    public void requireOrganization(String id) {
        var org = facts.organization(id);
        if (org == null) throw missing();
        if (!"ACTIVE".equals(org.getStatus())) throw conflict();
    }

    /** Guard the positive-membership SQL projection used by an already authorized LearningTask name search. */
    public void requireMembershipSearchEvidence(List<String> organizations) {
        if (organizations.isEmpty()) return;
        var orgs = facts.organizationFacts(organizations);
        for (var id : organizations) {
            var organization = orgs.get(id);
            if (organization == null) throw missing();
            if (!"ACTIVE".equals(organization.status())) throw conflict();
        }
        if (facts.corruptSource() != 0 || facts.corruptFacts() != 0) throw unavailable();
    }

    /** Evaluate in caller order. A verified match overrides unknown membership, never a missing or inactive scope. */
    public boolean allInAnyOrganization(List<String> persons, List<String> organizations, LocalDateTime at) {
        if (persons.isEmpty()) return true;
        return organizationCoverage(persons, organizations, at, true).containsAll(persons);
    }

    /** Exact current positive coverage, preserving caller order and unknown-evidence rejection. */
    public Set<String> peopleInAnyOrganization(List<String> persons, List<String> organizations, LocalDateTime at) {
        return organizationCoverage(persons, organizations, at, false);
    }

    private Set<String> organizationCoverage(List<String> persons, List<String> organizations, LocalDateTime at,
                                               boolean stopOnAbsent) {
        var covered = new java.util.HashSet<String>();
        if (persons.isEmpty() || organizations.isEmpty()) return covered;
        var orgs = facts.organizationFacts(organizations);
        boolean corrupt = facts.corruptSource() != 0 || facts.corruptFacts() != 0;
        for (int i = 0; i < persons.size(); i += 100) {
            var window = persons.subList(i, Math.min(i + 100, persons.size()));
            var heads = mapper.recipientHeads(window).stream()
                    .collect(Collectors.toMap(PersonRows.Head::getPersonId, Function.identity()));
            var memberships = mapper.candidateMemberships(window).stream()
                    .collect(Collectors.groupingBy(PersonRows.Membership::getPersonId));
            record Pair(String person, String organization) {}
            var locals = new HashMap<Pair, PersonRows.LocalMembership>();
            for (int j = 0; j < organizations.size(); j += 100) {
                var subset = organizations.subList(j, Math.min(j + 100, organizations.size()));
                for (var local : mapper.candidateLocalFacts(window, subset))
                    locals.put(new Pair(local.getPersonId(), local.getOrganizationId()), local);
            }
            for (String person : window) {
                boolean unknown = false;
                boolean matched = false;
                for (var id : organizations) {
                    var org = orgs.get(id);
                    if (org == null) throw missing();
                    if (!"ACTIVE".equals(org.status())) throw conflict();
                    if (corrupt) {
                        unknown = true;
                        continue;
                    }
                    var fact = PersonProjection.localMembership(person, id, heads.get(person),
                            locals.get(new Pair(person, id)), memberships.getOrDefault(person, List.of()), at);
                    if (fact.verification() != Verification.VERIFIED) unknown = true;
                    else if ("PRESENT".equals(fact.presence()) && fact.membershipId() != null) {
                        matched = true;
                        break;
                    }
                }
                if (!matched && unknown) throw unavailable();
                if (matched) covered.add(person);
                else if (stopOnAbsent) return covered;
            }
        }
        return covered;
    }

    public String cycle(String person, String organization, LocalDateTime now) {
        requireOrganization(organization);
        if (facts.corruptSource() != 0 || facts.corruptFacts() != 0 || facts.corruptPerson(person) != 0)
            throw unavailable();
        var fact = PersonProjection.localMembership(person, organization, facts.head(person), facts.localMembership(person, organization), facts.memberships(person), now);
        if (fact.verification() != Verification.VERIFIED) throw unavailable();
        return "PRESENT".equals(fact.presence()) ? fact.membershipId() : null;
    }

    public boolean sameCycle(String person, String organization, String membership, LocalDateTime at) {
        var org = facts.organization(organization);
        if (org == null || !"ACTIVE".equals(org.getStatus())) return false;
        return membership != null && membership.equals(cycle(person, organization, at));
    }

    /**
     * Future membership boundaries in the same primary snapshot as the duty proof.
     */
    public LocalDateTime nextMembershipChange(String person, LocalDateTime at, LocalDateTime limit) {
        var result = limit;
        for (var membership : facts.memberships(person)) {
            for (var boundary : new LocalDateTime[]{membership.getValidFrom(), membership.getValidUntil()}) {
                if (boundary != null && boundary.isAfter(at) && boundary.isBefore(result)) {
                    result = boundary;
                }
            }
        }
        return result;
    }

    public void verifyDirectoryFacts() {
        if (facts.corruptSource() != 0 || facts.corruptFacts() != 0) throw unavailable();
    }

    public List<String> people() {
        return managed.people();
    }

    public void requireMentor(String person) {
        if (mapper.mentorExists(person) != 1) throw missing();
    }

    public void requirePerson(String person) {
        var p = managed.profile(person);
        if (p == null) throw missing();
        if (!"ACTIVE".equals(p.getStatus())) throw conflict();
    }

    public MemberBinding memberBinding(long user, String org, LocalDateTime at) {
        var binding = managed.accountBinding(user);
        if (binding == null || !PersonBindingTrust.trusted(binding)) return null;
        requirePerson(binding.getPersonId());
        String membership = cycle(binding.getPersonId(), org, at);
        return membership == null ? null : new MemberBinding(binding.getPersonId(), binding.getId(), membership);
    }

    public boolean sameBindingCycle(long user, String person, String binding, String org, String membership, LocalDateTime at) {
        if (person == null || binding == null || membership == null) return false;
        var current = managed.accountBinding(user);
        if (current == null || !binding.equals(current.getId()) || !person.equals(current.getPersonId())) return false;
        if (!PersonBindingTrust.trusted(current)) return false;
        var profile = managed.profile(person);
        return profile != null && "ACTIVE".equals(profile.getStatus()) && sameCycle(person, org, membership, at);
    }

    public long accountForPerson(String person) {
        var profile = managed.profile(person);
        if (profile == null || !"ACTIVE".equals(profile.getStatus())) throw conflict();
        var binding = managed.personBinding(person);
        if (binding == null) throw conflict();
        requireTrustedBinding(binding);
        return binding.getUserId();
    }

    public String currentPerson(long user) {
        var b = managed.accountBinding(user);
        if (b == null) throw conflict();
        requireTrustedBinding(b);
        var p = managed.profile(b.getPersonId());
        if (p == null) throw unavailable();
        if (!"ACTIVE".equals(p.getStatus())) throw conflict();
        return b.getPersonId();
    }

    public String developmentStage(long user, LocalDateTime at) {
        return developmentStage(currentPerson(user), at);
    }

    public List<String> positiveOrganizations(long user, LocalDateTime at) {
        return positiveOrganizations(currentPerson(user), at);
    }

    public List<String> completeMemberships(long user, LocalDateTime at) {
        return completeMemberships(currentPerson(user), at);
    }

    public String cycle(long user, String org, LocalDateTime at) {
        return cycle(currentPerson(user), org, at);
    }

    public boolean sameCycle(long user, String org, String membership, LocalDateTime at) {
        var b = managed.accountBinding(user);
        return b != null && sameCycle(b.getPersonId(), org, membership, at);
    }

    public LocalDateTime nextMembershipChange(long user, LocalDateTime at, LocalDateTime limit) {
        var b = managed.accountBinding(user);
        return b == null ? limit : nextMembershipChange(b.getPersonId(), at, limit);
    }

    public PersonBusinessScope scope(String id) {
        return mapper.scope(id);
    }

    public PersonBusinessScope assignmentScope(String id) {
        return mapper.assignmentScope(id);
    }

    public List<PersonBusinessScope> forUser(long user) {
        return mapper.forUser(user);
    }

    public List<PersonBusinessScope> forAuthority(String authority) {
        return mapper.forAuthority(authority);
    }

    public void grant(PersonBusinessScope scope) {
        if (mapper.insertScope(scope) != 1) throw unavailable();
    }

    public void revoke(String id, long actor, String reason, LocalDateTime now) {
        if (mapper.revokeScope(id, actor, reason, now) != 1) throw conflict();
    }
}
