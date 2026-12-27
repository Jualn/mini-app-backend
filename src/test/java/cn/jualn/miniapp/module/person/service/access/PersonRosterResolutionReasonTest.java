package cn.jualn.miniapp.module.person.service.access;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.person.api.PersonResolutionReason;
import cn.jualn.miniapp.module.person.api.RegisteredMember;
import cn.jualn.miniapp.module.person.entity.PersonRows;
import cn.jualn.miniapp.module.person.mapper.ManagedPersonMapper;
import cn.jualn.miniapp.module.person.mapper.PersonBusinessMapper;
import cn.jualn.miniapp.module.person.mapper.PersonMapper;
import cn.jualn.miniapp.module.person.service.facts.PersonCatalog;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static cn.jualn.miniapp.module.person.api.PersonResolutionReason.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PersonRosterResolutionReasonTest {
    private static final String ORG = "org";
    private static final LocalDateTime AT = LocalDateTime.of(2026, 12, 1, 8, 0);
    private final PersonBusinessMapper batch = mock(PersonBusinessMapper.class);
    private final PersonMapper facts = mock(PersonMapper.class);
    private final PersonBusinessScopes scopes = new PersonBusinessScopes(batch, facts,
            mock(ManagedPersonMapper.class), mock(PersonCatalog.class));
    private PersonRows.Organization organization;

    @BeforeEach
    void setup() {
        organization = new PersonRows.Organization();
        organization.setId(ORG);
        organization.setStatus("ACTIVE");
        when(facts.organization(ORG)).thenReturn(organization);
        when(batch.rosterDependencies(ORG, AT)).thenReturn(List.of("member-cycle"));
    }

    @Test
    void missingOrNewUnconfirmedProofDoesNotBecomeAnEmptyCompleteRoster() {
        assertReason(ROSTER_UNCONFIRMED);
        var row = new PersonRows.RosterCompleteness();
        row.setOrganizationId(ORG);
        row.setStatus("UNCONFIRMED");
        when(batch.completeness(ORG)).thenReturn(row);
        assertReason(ROSTER_UNCONFIRMED);
        verify(batch, never()).currentMembers(anyString(), any());
    }

    @Test
    void verifiedRevocationAndInvalidationHaveDifferentReasonsFromCorruptEvidence() {
        proof("REVOKED", currentVersion());
        assertReason(ROSTER_REVOKED);
        proof("INVALIDATED", currentVersion());
        assertReason(ROSTER_CHANGED);
        proof("UNKNOWN_STATUS", currentVersion());
        assertReason(ROSTER_EVIDENCE_INVALID);
        proof("REVOKED", currentVersion());
        when(facts.event("proof-event")).thenReturn(null);
        assertReason(ROSTER_EVIDENCE_INVALID);
        verify(batch, never()).currentMembers(anyString(), any());
    }

    @Test
    void verifiedProofMustMatchCurrentMembershipVersion() {
        proof("COMPLETE", "outdated");
        assertReason(ROSTER_CHANGED);
        verify(batch, never()).currentMembers(anyString(), any());
        proof("COMPLETE", currentVersion());
        when(batch.currentMembers(ORG, AT)).thenReturn(List.of());
        assertEquals(List.of(), scopes.rosterMembers(ORG, AT));
    }

    @Test
    void explicitMemberFactFailureIsSpecificToStrictRosterResolution() {
        proof("COMPLETE", currentVersion());
        when(batch.currentMembers(ORG, AT)).thenReturn(List.of(new RegisteredMember("person", "cycle")));
        // No trusted head/locally verified cycle; independently confirmed unknown member fact.
        assertReason(MEMBER_FACTS_UNAVAILABLE);
        var ordinary = assertThrows(ContractProblemException.class, () -> scopes.registeredRoster(ORG, AT));
        assertEquals(Optional.empty(), PersonResolutionReason.findIn(ordinary));

        when(facts.corruptFacts()).thenReturn(1L);
        assertReason(MEMBER_FACTS_UNAVAILABLE);
        ordinary = assertThrows(ContractProblemException.class, () -> scopes.registeredRoster(ORG, AT));
        assertEquals(Optional.empty(), PersonResolutionReason.findIn(ordinary));
    }

    @Test
    void arbitraryPersistenceOrGenericDependencyFailureHasNoSpecificReason() {
        proof("COMPLETE", currentVersion());
        var persistence = new DataAccessResourceFailureException("private connection diagnostic");
        when(batch.currentMembers(ORG, AT)).thenThrow(persistence);
        assertSame(persistence, assertThrows(DataAccessResourceFailureException.class, () -> scopes.requireRoster(ORG, AT)));
        assertEquals(Optional.empty(), PersonResolutionReason.findIn(persistence));

        var generic = cn.jualn.miniapp.module.person.PersonProblems.unavailable();
        doThrow(generic).when(batch).currentMembers(ORG, AT);
        assertSame(generic, assertThrows(ContractProblemException.class, () -> scopes.requireRoster(ORG, AT)));
        assertEquals(Optional.empty(), PersonResolutionReason.findIn(generic));
    }

    @Test
    void unavailableOrganizationIsNotClassifiedAsRosterProofFailure() {
        when(facts.organization(ORG)).thenReturn(null);
        var missing = assertThrows(ContractProblemException.class, () -> scopes.requireRoster(ORG, AT));
        assertEquals(HttpStatus.NOT_FOUND, missing.getStatus());
        assertEquals(Optional.empty(), PersonResolutionReason.findIn(missing));
        when(facts.organization(ORG)).thenReturn(organization);
        organization.setStatus("INACTIVE");
        var inactive = assertThrows(ContractProblemException.class, () -> scopes.requireRoster(ORG, AT));
        assertEquals(HttpStatus.CONFLICT, inactive.getStatus());
        assertEquals(Optional.empty(), PersonResolutionReason.findIn(inactive));
        verify(batch, never()).completeness(anyString());
    }

    private void assertReason(PersonResolutionReason reason) {
        var failure = assertThrows(ContractProblemException.class, () -> scopes.requireRoster(ORG, AT));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, failure.getStatus());
        assertEquals("/problems/person-foundation-unavailable", failure.getType());
        assertEquals(Optional.of(reason), PersonResolutionReason.findIn(failure));
    }

    private String currentVersion() {
        return scopes.membershipVersion(ORG, AT);
    }

    private void proof(String status, String confirmedVersion) {
        var row = new PersonRows.RosterCompleteness();
        row.setOrganizationId(ORG);
        row.setStatus(status);
        row.setRevision(1);
        row.setConfirmedMembershipVersion(confirmedVersion);
        row.setConfirmedBy(9L);
        row.setConfirmedAt(AT);
        row.setLastChangeId("proof-event");
        row.setSourceReference("source");
        var event = new PersonRows.Event();
        event.setAggregateType("ROSTER_COMPLETE");
        event.setAggregateId(ORG);
        event.setAggregateVersion(1);
        event.setAfterJson("""
                {"status":"%s","confirmedMembershipVersion":"%s","confirmedByUserId":"9","verificationReference":"source"}
                """.formatted(status, confirmedVersion));
        when(batch.completeness(ORG)).thenReturn(row);
        when(facts.event("proof-event")).thenReturn(event);
        when(batch.rosterHistoryCount(ORG)).thenReturn(1L);
    }
}
