package cn.jualn.miniapp.module.person.service.facts;

import cn.jualn.miniapp.module.person.entity.PersonRows;
import cn.jualn.miniapp.module.person.mapper.PersonMapper;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PartyInitialStageTest {
    private final PersonMapper mapper = mock(PersonMapper.class);
    private final PersonFactHeads heads = mock(PersonFactHeads.class);
    private final PersonCatalog catalog = mock(PersonCatalog.class);
    private final PersonIdentityFacts identities = new PersonIdentityFacts(mapper, mock(PersonFactReaders.class),
            catalog, mock(PersonFactJournal.class), mock(PersonFactAccess.class), heads);
    private final PersonReadContext context = mock(PersonReadContext.class);

    private PersonRows.Head pristine() {
        var head = new PersonRows.Head();
        head.setPersonId("p"); head.setRevision(1); head.setLastChangeId("registration");
        head.setIdentityVerification("UNKNOWN"); head.setMembershipVerification("UNKNOWN");
        when(heads.head("p")).thenReturn(head);
        when(heads.mutable("p", head)).thenReturn(head);
        when(mapper.experiences("p")).thenReturn(List.of());
        return head;
    }

    @Test void firstStageCanBeRecordedWithoutInventingHistoricalDate() {
        var head = pristine();
        assertTrue(identities.initialStageUnrecorded("p", context));
        when(context.evaluatedAt()).thenReturn(LocalDateTime.of(2026, 12, 21, 10, 0));
        when(catalog.confirmed("PARTY_ACTIVIST")).thenReturn(true);
        when(mapper.openExperience(any())).thenReturn(1);
        TransactionSynchronizationManager.initSynchronization();
        try {
            identities.correctStageFromPartyPlan(7L, "p", "PARTY_ACTIVIST", "材料已确认", "ref", "key", context, null);
            assertEquals("VERIFIED", head.getIdentityVerification());
            assertEquals("PARTY_ACTIVIST", head.getStageId());
            var experience = ArgumentCaptor.forClass(PersonMapper.Experience.class);
            verify(mapper).openExperience(experience.capture());
            assertNull(experience.getValue().effectiveOn());
            assertFalse(identities.initialStageUnrecorded("p", context));
        } finally { TransactionSynchronizationManager.clearSynchronization(); }
    }

    @Test void markedUnknownDisputedAndHistoricalIdentityAreNotInitialRegistration() {
        var head = pristine();
        head.setIdentityChangeId("prior-decision");
        assertFalse(identities.initialStageUnrecorded("p", context));
        assertThrows(ContractProblemException.class, () -> identities.correctStageFromPartyPlan(7L, "p", "PARTY_ACTIVIST", "reason", "ref", "key", context, null));
        head.setIdentityChangeId(null); head.setIdentityVerification("DISPUTED");
        assertFalse(identities.initialStageUnrecorded("p", context));
        head.setIdentityVerification("UNKNOWN");
        when(mapper.experiences("p")).thenReturn(List.of(new PersonMapper.Experience("e", "p", "PARTY_ACTIVIST", null, LocalDate.of(2025, 1, 1), LocalDate.of(2025, 2, 1))));
        assertFalse(identities.initialStageUnrecorded("p", context));
        verify(mapper, never()).openExperience(any());
    }
}
