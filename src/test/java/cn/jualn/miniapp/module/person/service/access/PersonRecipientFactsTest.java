package cn.jualn.miniapp.module.person.service.access;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.person.api.RegisteredMember;
import cn.jualn.miniapp.module.person.entity.ManagedPersonRows;
import cn.jualn.miniapp.module.person.entity.PersonRows;
import cn.jualn.miniapp.module.person.mapper.ManagedPersonMapper;
import cn.jualn.miniapp.module.person.mapper.PersonBusinessMapper;
import cn.jualn.miniapp.module.person.mapper.PersonMapper;
import cn.jualn.miniapp.module.person.service.facts.PersonCatalog;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PersonRecipientFactsTest {
    private static final LocalDateTime AT = LocalDateTime.of(2026, 12, 1, 9, 0);
    private final PersonBusinessMapper batch = mock(PersonBusinessMapper.class);
    private final PersonMapper facts = mock(PersonMapper.class);
    private final ManagedPersonMapper managed = mock(ManagedPersonMapper.class);
    private final PersonBusinessScopes scopes = new PersonBusinessScopes(batch, facts, managed, mock(PersonCatalog.class));

    @Test
    void positiveOrganizationsBatchReadRepeatedCyclesAndSkipInactiveOrganizations() {
        var previous = organizationCycle("a", "previous", AT.minusDays(3), AT.minusDays(1));
        var current = organizationCycle("a", "current", AT.minusDays(1), null);
        var inactive = organizationCycle("b", "inactive", AT.minusDays(1), null);
        var organizations = List.of("a", "b");
        var active = new cn.jualn.miniapp.module.person.api.OrganizationFact("a", "A", "ACTIVE");
        when(facts.memberships("person")).thenReturn(List.of(previous, current, inactive));
        when(facts.head("person")).thenReturn(complete("person"));
        when(facts.organizationFacts(organizations)).thenReturn(Map.of("a", active, "b",
                new cn.jualn.miniapp.module.person.api.OrganizationFact("b", "B", "INACTIVE")));
        assertEquals(List.of("a"), scopes.positiveOrganizations("person", AT));
        verify(batch).candidateLocalFacts(List.of("person"), List.of("a"));
        verify(facts, never()).organization(anyString());
        verify(facts, never()).localMembership(anyString(), anyString());

        when(facts.organizationFacts(organizations)).thenReturn(Map.of("a", active));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, assertThrows(ContractProblemException.class,
                () -> scopes.positiveOrganizations("person", AT)).getStatus());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ContractProblemException.class,
                () -> scopes.completeMemberships("person", AT)).getStatus());
    }

    @Test
    void displayFactsUseOnePageAndKeepUnknownStageOptional() {
        var people = List.of("first", "second");
        var first = complete("first");
        first.setIdentityVerification("VERIFIED");
        first.setIdentityPresence("RECORDED");
        first.setIdentityStatus("ACTIVE");
        first.setIdentityValidFrom(AT);
        first.setStageId("candidate");
        var row = organizationCycle("a", "current", AT, null);
        row.setPersonId("first");
        var organization = new cn.jualn.miniapp.module.person.api.OrganizationFact("a", "A", "ACTIVE");
        when(batch.recipientHeads(people)).thenReturn(List.of(first));
        when(batch.candidateMemberships(people)).thenReturn(List.of(row));
        when(facts.organizationFacts(List.of("a"))).thenReturn(Map.of("a", organization));
        assertEquals(Map.of("first", List.of(organization), "second", List.of()),
                scopes.positiveOrganizationFacts(people, AT));
        assertEquals(Map.of("first", "candidate"), scopes.developmentStages(people, AT, false));
        assertThrows(ContractProblemException.class, () -> scopes.developmentStages(people, AT, true));
        verify(batch, times(3)).recipientHeads(people);
        verify(batch).candidateMemberships(people);
        verify(facts, never()).head(anyString());
        verify(facts, never()).organization(anyString());
        verify(facts, never()).corruptPerson(anyString());
        assertThrows(ContractProblemException.class,
                () -> scopes.peopleInAnyOrganization(people, List.of("a"), AT));
        when(batch.recipientHeads(people)).thenReturn(List.of(first, complete("second")));
        assertEquals(Set.of("first"), scopes.peopleInAnyOrganization(people, List.of("a"), AT));
        assertFalse(scopes.allInAnyOrganization(people, List.of("a"), AT));
        when(facts.corruptFacts()).thenReturn(1L);
        assertEquals(Map.of(), scopes.developmentStages(people, AT, false));
        assertThrows(ContractProblemException.class, () -> scopes.positiveOrganizationFacts(people, AT));
    }

    @Test
    void rosterFilterChecksStageOnlyForVerifiedCurrentMembers() {
        var ids = List.of("outside", "inside");
        var h = new PersonRows.Head();
        h.setPersonId("inside");
        h.setMembershipVerification("VERIFIED");
        h.setMembershipVerifiedBy(9L);
        h.setIdentityVerification("VERIFIED");
        h.setIdentityPresence("RECORDED");
        h.setIdentityStatus("ACTIVE");
        h.setIdentityValidFrom(AT);
        h.setStageId("candidate");
        var row = new PersonRows.Membership();
        row.setPersonId("inside");
        row.setOrganizationId("branch");
        row.setId("cycle");
        row.setValidFrom(AT);
        when(batch.recipientHeads(ids)).thenReturn(List.of(h));
        when(batch.candidateMemberships(ids)).thenReturn(List.of(row));
        when(facts.organizationFacts(List.of("branch"))).thenReturn(Map.of("branch",
                new cn.jualn.miniapp.module.person.api.OrganizationFact("branch", "Branch", "ACTIVE")));
        assertEquals(List.of("inside"), scopes.filterRoster(ids, "branch", Set.of("candidate"), AT));
        h.setIdentityVerification("UNKNOWN");
        assertThrows(ContractProblemException.class, () -> scopes.filterRoster(ids, "branch", Set.of("candidate"), AT));
        row.setValidUntil(AT);
        assertTrue(scopes.filterRoster(ids, "branch", Set.of("candidate"), AT).isEmpty());
        verify(facts, never()).head(anyString());
    }

    @Test
    void trustedActiveAssignmentsOnlyAndMissingLifecycleIsNotDenial() {
        var users = List.of(1L, 2L, 3L, 4L, 5L);
        var unverified = binding(4L, "p4", "ADMIN_MANUAL");
        unverified.setSourceReference(" ");
        when(batch.recipientBindings(users)).thenReturn(List.of(binding(1, "p1", "ADMIN_MANUAL"),
                binding(2, "p2", "ROSTER_EXACT_MATCH"), binding(3, "p3", "ADMIN_MANUAL"), unverified));
        var p1 = profile("p1", "ACTIVE");
        var p2 = profile("p2", "ACTIVE");
        var p3 = profile("p3", "ARCHIVED");
        when(batch.recipientProfiles(List.of("p1", "p2", "p3"))).thenReturn(List.of(p3, p2, p1))
                .thenReturn(List.of(p1, p3));
        assertEquals(Map.of(1L, "p1", 2L, "p2"), scopes.trustedActivePersons(users));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE,
                assertThrows(ContractProblemException.class, () -> scopes.trustedActivePersons(users)).getStatus());
        verifyNoInteractions(managed);
    }

    @Test
    void exactOrganizationUsesLocalOrCompleteProofAndHalfOpenMembershipPeriods() {
        var persons = List.of("local", "complete", "future", "expired", "absent");
        activeOrganization();
        when(batch.recipientHeads(persons)).thenReturn(List.of(complete("complete"), complete("expired"),
                complete("future"), complete("absent")));
        var local = new PersonRows.LocalMembership();
        local.setPersonId("local");
        local.setVerifiedBy(33L);
        local.setVerifiedAt(AT);
        local.setOrganizationId("A");
        when(batch.recipientLocalFacts(persons, "A")).thenReturn(List.of(local));
        when(batch.recipientMemberships(persons, "A")).thenReturn(List.of(
                membership("local", AT, null), membership("complete", AT, AT.plusSeconds(1)),
                membership("expired", AT.minusDays(1), AT), membership("future", AT.plusDays(1), null)));
        assertEquals(Set.of("local", "complete"), scopes.verifiedCurrentMembers("A", persons, AT));
        verify(facts).corruptSource();
        verify(facts).corruptFacts();
        verify(facts, never()).memberships(anyString());
        verify(batch).recipientMemberships(persons, "A");
    }

    @Test
    void oneUnknownPersonOrCorruptSourceStopsTheBatchRatherThanReturningPartialSuccess() {
        activeOrganization();
        var persons = List.of("verified", "unknown");
        when(batch.recipientHeads(persons)).thenReturn(List.of(complete("verified")));
        when(batch.recipientMemberships(persons, "A")).thenReturn(List.of(membership("verified", AT, null)));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE,
                assertThrows(ContractProblemException.class,
                        () -> scopes.verifiedCurrentMembers("A", persons, AT)).getStatus());
        when(facts.corruptSource()).thenReturn(1L);
        assertThrows(ContractProblemException.class, () -> scopes.verifiedCurrentMembers("A", persons, AT));
        verify(batch).recipientHeads(persons);
    }

    @Test
    void rosterVerifiesEveryCycleInBoundedWindowsAndRejectsReplacedCycles() {
        activeOrganization();
        var ids = java.util.stream.IntStream.range(0, 101).mapToObj(i -> "p" + i).toList();
        var members = ids.stream().map(id -> new RegisteredMember(id, "cycle-" + id)).toList();
        when(batch.currentMembers("A", AT)).thenReturn(members);
        when(batch.recipientHeads(anyList())).thenAnswer(call -> call.<List<String>>getArgument(0)
                .stream().map(PersonRecipientFactsTest::complete).toList());
        when(batch.recipientMemberships(anyList(), eq("A"))).thenAnswer(call -> call.<List<String>>getArgument(0)
                .stream().map(id -> membership(id, AT, null)).toList());
        assertEquals(members, scopes.registeredRoster("A", AT));
        verify(batch).recipientHeads(ids.subList(0, 100));
        verify(batch).recipientHeads(ids.subList(100, 101));
        verify(facts).corruptFacts();
        verify(facts, never()).memberships(anyString());
        when(batch.currentMembers("A", AT)).thenReturn(List.of(new RegisteredMember("p0", "old-cycle")));
        assertThrows(ContractProblemException.class, () -> scopes.registeredRoster("A", AT));
    }

    @Test
    void registrationNamesRequireTrustedBindingWithoutAddingLifecycleEligibility() {
        var users = List.of(1L, 2L, 3L);
        when(batch.recipientBindings(users)).thenReturn(List.of(binding(1, "p1", "ADMIN_MANUAL"),
                binding(2, "p2", "UNVERIFIED")));
        assertEquals(Map.of(1L, "p1"), scopes.trustedBoundPersons(users));
        verify(batch, never()).recipientProfiles(anyList());
    }

    @Test
    void orderedCoverageAllowsAnExactMatchAfterUnknownButDoesNotIgnoreInvalidScopes() {
        var ids = List.of("p");
        var orgs = List.of("unknown", "A", "missing");
        var active = new cn.jualn.miniapp.module.person.api.OrganizationFact("A", "A", "ACTIVE");
        var unknown = new cn.jualn.miniapp.module.person.api.OrganizationFact("unknown", "U", "ACTIVE");
        when(facts.organizationFacts(anyList())).thenReturn(Map.of("A", active, "unknown", unknown));
        when(batch.candidateMemberships(ids)).thenReturn(List.of(membership("p", AT, null)));
        var local = new PersonRows.LocalMembership();
        local.setPersonId("p");
        local.setOrganizationId("A");
        local.setVerifiedBy(9);
        local.setVerifiedAt(AT);
        when(batch.candidateLocalFacts(ids, orgs)).thenReturn(List.of(local));
        assertTrue(scopes.allInAnyOrganization(ids, orgs, AT));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, assertThrows(ContractProblemException.class,
                () -> scopes.allInAnyOrganization(ids, List.of("unknown"), AT)).getStatus());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ContractProblemException.class,
                () -> scopes.allInAnyOrganization(ids, List.of("unknown", "missing", "A"), AT)).getStatus());
        when(batch.recipientHeads(ids)).thenReturn(List.of(complete("p")));
        assertFalse(scopes.allInAnyOrganization(ids, List.of("unknown"), AT));
    }

    @Test
    void batchDeliveryPreservesUnavailableAndUntrustedSubjects() {
        var ids = List.of("p1", "p2", "archived", "missing");
        var trusted = binding(1L, "p1", "ROSTER_EXACT_MATCH");
        trusted.setId("b1");
        when(batch.personBindings(ids)).thenReturn(List.of(trusted, binding(2L, "p2", "UNVERIFIED")));
        when(batch.recipientProfiles(ids)).thenReturn(List.of(profile("p1","ACTIVE"), profile("p2","ACTIVE"),
                profile("archived","ARCHIVED")));
        var result = scopes.deliveryBindings(ids);
        assertEquals("b1", result.get("p1").bindingId());
        assertEquals("VERIFICATION_REQUIRED", result.get("p2").status());
        assertNull(result.get("p2").userId());
        assertEquals("ARCHIVED", result.get("archived").status());
        assertFalse(result.containsKey("missing"));
    }

    private void activeOrganization() {
        var org = new PersonRows.Organization();
        org.setId("A");
        org.setStatus("ACTIVE");
        when(facts.organization("A")).thenReturn(org);
    }

    private static ManagedPersonRows.Binding binding(long user, String id, String method) {
        var row = new ManagedPersonRows.Binding();
        row.setUserId(user);
        row.setPersonId(id);
        row.setStatus("ACTIVE");
        row.setVerificationMethod(method);
        row.setSourceReference("verified");
        return row;
    }

    private static ManagedPersonRows.Profile profile(String id, String status) {
        var row = new ManagedPersonRows.Profile();
        row.setId(id);
        row.setStatus(status);
        return row;
    }

    private static PersonRows.Head complete(String id) {
        var row = new PersonRows.Head();
        row.setPersonId(id);
        row.setMembershipVerification("VERIFIED");
        row.setMembershipVerifiedBy(33L);
        row.setMembershipVerifiedAt(AT);
        return row;
    }

    private static PersonRows.Membership membership(String id, LocalDateTime from, LocalDateTime until) {
        var row = new PersonRows.Membership();
        row.setPersonId(id);
        row.setOrganizationId("A");
        row.setId("cycle-" + id);
        row.setValidFrom(from);
        row.setValidUntil(until);
        return row;
    }
    private static PersonRows.Membership organizationCycle(String organization, String id,
            LocalDateTime from, LocalDateTime until) {
        var row = new PersonRows.Membership();
        row.setPersonId("person");
        row.setOrganizationId(organization);
        row.setId(id);
        row.setValidFrom(from);
        row.setValidUntil(until);
        return row;
    }

}
