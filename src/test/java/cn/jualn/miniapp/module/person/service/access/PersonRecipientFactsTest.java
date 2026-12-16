package cn.jualn.miniapp.module.person.service.access;

import cn.jualn.miniapp.common.exception.ContractProblemException;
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
}
