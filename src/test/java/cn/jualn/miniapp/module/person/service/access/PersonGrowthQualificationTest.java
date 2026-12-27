package cn.jualn.miniapp.module.person.service.access;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.person.entity.PersonRows;
import org.junit.jupiter.api.Test;
import java.time.LocalDateTime;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PersonGrowthQualificationTest {
    PersonRows.Head head(String stage){var h=new PersonRows.Head();h.setIdentityVerification("VERIFIED");h.setIdentityPresence("RECORDED");h.setIdentityStatus("ACTIVE");h.setIdentityVerifiedAt(LocalDateTime.of(2026,1,1,0,0));h.setIdentityVerifiedBy(1L);h.setIdentityValidFrom(h.getIdentityVerifiedAt());h.setStageId(stage);return h;}
    @Test void onlyFourFormalStagesPublishAndBirthdayRequiresMembershipStage(){
        var now=LocalDateTime.of(2026,11,1,0,0);
        for(String stage:List.of("PARTY_ACTIVIST","PARTY_DEVELOPMENT_CANDIDATE"))assertEquals(List.of("GROWTH"),PersonGrowthQualification.types(head(stage),now));
        for(String stage:List.of("PROBATIONARY_PARTY_MEMBER","FULL_PARTY_MEMBER"))assertEquals(List.of("GROWTH","POLITICAL_BIRTHDAY"),PersonGrowthQualification.types(head(stage),now));
        assertTrue(PersonGrowthQualification.types(head("EXPECTED_PARTY_MEMBER"),now).isEmpty());
    }
    @Test void validityIsHalfOpenAndHistoricalVerificationCannotReplaceCurrentIdentity(){
        var now=LocalDateTime.of(2026,11,1,0,0);var h=head("FULL_PARTY_MEMBER");h.setIdentityValidUntil(now);assertTrue(PersonGrowthQualification.types(h,now).isEmpty());
        h.setIdentityValidUntil(null);h.setIdentityValidFrom(now.plusSeconds(1));assertTrue(PersonGrowthQualification.types(h,now).isEmpty());
        h.setIdentityValidFrom(now);h.setIdentityVerification("UNKNOWN");assertTrue(PersonGrowthQualification.types(h,now).isEmpty());
        h.setIdentityVerification("VERIFIED");h.setIdentityStatus("INACTIVE");assertTrue(PersonGrowthQualification.types(h,now).isEmpty());
    }
    @Test void distinguishesInvalidSourceFromLookupFailureAndUnboundAccount() {
        var facts = mock(cn.jualn.miniapp.module.person.mapper.PersonMapper.class);
        var profiles = mock(cn.jualn.miniapp.module.person.mapper.ManagedPersonMapper.class);
        var service = new PersonGrowthQualification(facts, profiles,
                mock(cn.jualn.miniapp.module.authorization.service.access.TransactionalAuthorization.class));
        var db = new org.springframework.dao.DataAccessResourceFailureException("private SQL");
        when(facts.corruptSource()).thenReturn(1L).thenThrow(db).thenReturn(0L);

        var invalid = assertThrows(ContractProblemException.class, () -> service.memberships(1));
        assertEquals("SOURCE_INTEGRITY", invalid.getDiagnostic());
        assertNull(invalid.getCause());
        var unavailable = assertThrows(ContractProblemException.class, () -> service.memberships(1));
        assertEquals("PERSON_LOOKUP", unavailable.getDiagnostic());
        assertSame(db, unavailable.getCause());
        verifyNoInteractions(profiles);
        assertNull(service.memberships(1).personId());
    }

    @Test void trustedRosterBindingAndLocalPositiveMembershipDoNotRequireGlobalRosterCompleteness(){
        var facts=mock(cn.jualn.miniapp.module.person.mapper.PersonMapper.class);var profiles=mock(cn.jualn.miniapp.module.person.mapper.ManagedPersonMapper.class);var service=new PersonGrowthQualification(facts,profiles,mock(cn.jualn.miniapp.module.authorization.service.access.TransactionalAuthorization.class));
        var at=LocalDateTime.of(2026,11,1,0,0);when(facts.now()).thenReturn(at);
        var binding=new cn.jualn.miniapp.module.person.entity.ManagedPersonRows.Binding();binding.setId("binding");binding.setPersonId("person");binding.setStatus("ACTIVE");binding.setVerificationMethod("ROSTER_EXACT_MATCH");binding.setSourceReference("confirmed-roster");when(profiles.accountBinding(1)).thenReturn(binding);
        var profile=new cn.jualn.miniapp.module.person.entity.ManagedPersonRows.Profile();profile.setStatus("ACTIVE");when(profiles.profile("person")).thenReturn(profile);var h=head("FULL_PARTY_MEMBER");h.setMembershipVerification("UNKNOWN");when(facts.head("person")).thenReturn(h);
        var local = new cn.jualn.miniapp.module.person.mapper.PersonMapper.BranchMembership(
                "branch", "branch", "cycle", at, null, "PRESENT", "cycle", 9L, at);
        var stale = new cn.jualn.miniapp.module.person.mapper.PersonMapper.BranchMembership(
                "other", "other", "current", at, null, "PRESENT", "prior", 9L, at);
        var expired = new cn.jualn.miniapp.module.person.mapper.PersonMapper.BranchMembership(
                "expired", "expired", "old", at.minusDays(1), at, "PRESENT", "old", 9L, at);
        when(facts.branchMemberships("person", null)).thenReturn(List.of(local, stale, expired));
        when(facts.branchMemberships("person", "branch")).thenReturn(List.of(local));
        assertEquals("person", service.requirePublisher(1, "branch", "POLITICAL_BIRTHDAY"));
        assertTrue(service.member(1, "branch"));
        assertEquals(java.util.Set.of("branch"), service.memberships(1).branches());
        verify(facts, never()).localMembership(anyString(), anyString());
        h.setMembershipVerification("VERIFIED");
        h.setMembershipVerifiedBy(9L);
        h.setMembershipVerifiedAt(at);
        assertEquals(java.util.Set.of("branch", "other"), service.memberships(1).branches());
        assertThrows(ContractProblemException.class, () -> service.requirePublisher(1, "expired", "GROWTH"));
        binding.setVerificationMethod("LEGACY_UNVERIFIED");assertEquals(503,assertThrows(cn.jualn.miniapp.common.exception.ContractProblemException.class,()->service.currentPerson(1)).getStatus().value());
    }
}
