package cn.jualn.miniapp.module.person.service.roster;

import cn.jualn.miniapp.module.authorization.service.access.TransactionalAuthorization;
import cn.jualn.miniapp.module.person.entity.ManagedPersonRows;
import cn.jualn.miniapp.module.person.mapper.ManagedPersonMapper;
import cn.jualn.miniapp.module.person.mapper.PersonMapper;
import cn.jualn.miniapp.module.person.mapper.PartyMemberPageMapper;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.person.entity.PersonRows.PartyMember;
import cn.jualn.miniapp.module.person.mapper.PersonnelAccountMapper;
import cn.jualn.miniapp.module.person.model.LocalMembership;
import cn.jualn.miniapp.module.person.service.facts.PersonIdentityFacts;
import cn.jualn.miniapp.module.person.service.facts.PersonCatalog;
import cn.jualn.miniapp.module.person.service.profile.ManagedPersonService;
import cn.jualn.miniapp.module.person.service.facts.PersonFactReaders;
import cn.jualn.miniapp.module.person.service.facts.PersonReadContext;
import cn.jualn.miniapp.module.person.service.profile.ManagedPersonAccess;
import cn.jualn.miniapp.module.person.service.profile.ManagedPersonIdentifierService;
import cn.jualn.miniapp.module.person.service.profile.PersonIdentifierNamespaces;
import cn.jualn.miniapp.module.person.service.support.ManagedPersonJournal;
import cn.jualn.miniapp.module.person.service.support.PersonPrivateData;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class PartyPersonnelDirectoryTest {

    @Test
    void membersReturnDecryptedStudentNumberAndKeepMaskedProjection() {
        var corrections = mock(PartyPersonnelCorrections.class);
        var readers = mock(PersonFactReaders.class);
        var mapper = mock(PersonMapper.class);
        var access = mock(RosterAccess.class);
        var authorization = mock(TransactionalAuthorization.class);
        var persons = mock(ManagedPersonMapper.class);
        var secrets = new PersonPrivateData(
                Base64.getEncoder().encodeToString(new byte[32]),
                Base64.getEncoder().encodeToString(new byte[32]));
        var identifiers = new ManagedPersonIdentifierService(readers, mapper, persons, mock(ManagedPersonAccess.class),
                mock(ManagedPersonJournal.class), secrets,
                new PersonIdentifierNamespaces("CAMPUS_STUDENT_NUMBER", "学号"));
        var batch = mock(PartyMemberPageMapper.class);
        var directory = new PartyPersonnelDirectory(corrections, readers, mapper, access, authorization, persons, identifiers, org.mockito.Mockito.mock(cn.jualn.miniapp.module.person.mapper.PersonnelAccountMapper.class), batch);

        var context = mock(PersonReadContext.class);
        var at = LocalDateTime.of(2026, 11, 17, 0, 0);
        when(context.evaluatedAt()).thenReturn(at);
        when(readers.open(7L)).thenReturn(context);
        when(mapper.corruptOrganizationMembers(any())).thenReturn(0L);
        when(mapper.partyMemberCount(any())).thenReturn(1L);
        when(mapper.partyMembers(any())).thenReturn(List.of(
                new cn.jualn.miniapp.module.person.entity.PersonRows.PartyMember("person", "membership", "organization", "张同学")));
        when(readers.identity("person", context)).thenReturn(new PersonFactReaders.IdentityFact(context,
                PersonFactReaders.Outcome.KNOWN, null, "RECORDED", "FULL_PARTY_MEMBER", "ACTIVE",
                null, null, "1", "test"));
        when(corrections.editable(7L, "organization", "person", context)).thenReturn(List.of());

        var number = new ManagedPersonRows.Identifier();
        number.setId("identifier");
        number.setPersonId("person");
        number.setNamespace("CAMPUS_STUDENT_NUMBER");
        number.setStatus("ACTIVE");
        number.setVerification("VERIFIED");
        number.setValueMasked("***");
        number.setPrivateValue(secrets.encrypt("person-identifier:identifier",
                "001234".getBytes(StandardCharsets.UTF_8)));
        when(persons.identifiers("person")).thenReturn(List.of(number));

        when(batch.facts(List.of("person"), 7L, "organization")).thenReturn(List.of(new PartyMemberPageMapper.Facts(
                "person", "ACTIVE", null, null, false, false, null, null, null, null, null, null, false)));
        when(batch.activeRosterIdentifiers(List.of("person"), identifiers.rosterNamespace())).thenReturn(List.of(number));
        var member = directory.members(7L, "organization", 1, 20, null).items().get(0);

        assertEquals("***", member.studentNumberMasked());
        assertEquals("001234", member.studentNumber());
        assertNull(member.cohort());
        assertNull(member.stageHistory());

        var since = LocalDate.of(2025, 6, 15);
        when(mapper.experiences("person")).thenReturn(List.of(
                new PersonMapper.Experience("current", "person", "FULL_PARTY_MEMBER", "mine", since, null),
                new PersonMapper.Experience("previous", "person", "PARTY_ACTIVIST", "other", null, since)));
        when(mapper.cohort("mine")).thenReturn(new PersonMapper.Cohort(
                "mine", "organization", "FULL_PARTY_MEMBER", 3, null));
        when(mapper.cohort("other")).thenReturn(new PersonMapper.Cohort(
                "other", "different-organization", "PARTY_ACTIVIST", 2, null));
        when(access.allows(7L, "organization", "READ", at)).thenReturn(true);

        when(batch.facts(List.of("person"), 7L, "organization")).thenReturn(List.of(new PartyMemberPageMapper.Facts(
                "person", "ACTIVE", null, null, false, false, "FULL_PARTY_MEMBER", since,
                "mine", "FULL_PARTY_MEMBER", 3, null, false)));
        var listed = directory.members(7L, "organization", 1, 20, null).items().get(0);
        assertEquals("mine", listed.cohort().cohortId());
        assertEquals(since, listed.stageEffectiveOn());
        assertNull(listed.stageHistory());
        var detail = directory.member(7L, "organization", "person");
        assertEquals(2, detail.stageHistory().size());
        assertEquals(listed.cohort(), detail.stageHistory().get(0).cohort());
        assertNull(detail.stageHistory().get(1).cohort());

        when(access.allows(7L, "organization", "READ", at)).thenReturn(false);
        assertNull(directory.member(7L, "organization", "person").stageHistory());
    }

    @Test
    void currentPageOnlyIsEnrichedAndPersonSpecificRightsAreNotShared() {
        var context = mock(PersonReadContext.class);
        var at = LocalDateTime.of(2026, 11, 17, 0, 0);
        var readers = mock(PersonFactReaders.class);
        var persons = mock(ManagedPersonMapper.class);
        var mapper = mock(PersonMapper.class);
        var access = mock(RosterAccess.class);
        var batch = mock(PartyMemberPageMapper.class);
        var identifiers = mock(ManagedPersonIdentifierService.class);
        var personAccess = mock(ManagedPersonAccess.class);
        var corrections = new PartyPersonnelCorrections(access, mapper, personAccess, readers, persons,
                mock(ManagedPersonService.class), identifiers, mock(PersonIdentityFacts.class),
                mock(PersonCatalog.class), mock(PersonPrivateData.class));
        var directory = new PartyPersonnelDirectory(corrections, readers, mapper, access,
                mock(TransactionalAuthorization.class), persons, identifiers, mock(PersonnelAccountMapper.class), batch);
        String org = "org";
        var ids = List.of("self", "unverified-number", "supplement", "outside-write");
        var operations = List.of("MAINTAIN_PROFILE", "READ", "REMOVE");
        when(context.evaluatedAt()).thenReturn(at);
        when(readers.open(7L)).thenReturn(context);
        when(mapper.partyMemberCount(any())).thenReturn(37L);
        when(mapper.partyMembers(any())).thenReturn(ids.stream().map(p -> new PartyMember(p, "m-" + p, org, p)).toList());
        when(identifiers.rosterNamespace()).thenReturn("SCHOOL");
        var unknownNumber = new ManagedPersonRows.Identifier();
        unknownNumber.setPersonId(ids.get(1));
        unknownNumber.setVerification("UNKNOWN");
        when(batch.activeRosterIdentifiers(ids, "SCHOOL")).thenReturn(List.of(unknownNumber));
        var since = LocalDate.of(2025,6,15);
        when(batch.facts(ids, 7L, org)).thenReturn(List.of(
                facts(ids.get(2), false, "STAGE", since), facts(ids.get(0), true, "STAGE", since),
                facts(ids.get(3), false, "STAGE", since), facts(ids.get(1), false, "OLD-STAGE", since)));
        when(access.operations(7L, org, at)).thenReturn(operations);
        when(access.canAddToAnotherOrganization(7L, org, at)).thenReturn(true);
        for (var p : ids) {
            when(readers.identity(p, context)).thenReturn(new PersonFactReaders.IdentityFact(context,
                    PersonFactReaders.Outcome.KNOWN, null, "RECORDED", "STAGE", "ACTIVE", null, null, "1", "test"));
            var local = mock(LocalMembership.class);
            when(local.presence()).thenReturn("PRESENT");
            when(readers.localMembership(p, org, context)).thenReturn(
                    new PersonFactReaders.LocalMembershipFact(context, PersonFactReaders.Outcome.KNOWN, null, local));
        }
        when(personAccess.optionalWrite(7L, ids.get(1), at)).thenReturn(true);
        when(access.coversRecordedPersonnel(7L, ids.get(2), at)).thenReturn(true);
        when(readers.memberships(ids.get(3), context)).thenReturn(new PersonFactReaders.MembershipFact(context,
                PersonFactReaders.Outcome.INDETERMINATE, "DISPUTED", null, null, null));

        var result = directory.members(7L, org, 2, 4, null);
        assertEquals(ids, result.items().stream().map(PartyPersonnelDirectory.Member::personId).toList());
        assertEquals(37, result.totalItems());
        assertEquals(2, result.page());
        assertEquals(4, result.pageSize());
        var self = result.items().get(0);
        assertEquals(List.of("READ"), self.allowedOperations());
        assertEquals(List.of(), self.editableFields());
        assertFalse(self.canRemove());
        assertFalse(self.canAddAffiliation());
        var unverified = result.items().get(1);
        assertNull(unverified.studentNumber());
        assertNull(unverified.studentNumberMasked());
        assertNull(unverified.cohort());
        assertNull(unverified.stageEffectiveOn());
        assertEquals(List.of("realName", "majorClass", "admissionYear", "stageId", "stageEffectiveOn", "cohortId"),
                unverified.editableFields());
        assertEquals(operations, unverified.allowedOperations());
        assertTrue(unverified.canRemove());
        assertTrue(unverified.canAddAffiliation());
        assertTrue(result.items().get(2).editableFields().contains("studentNumber"));
        assertEquals(List.of(), result.items().get(3).editableFields());
        assertNull(result.items().get(2).cohort());
        assertEquals(since, result.items().get(2).stageEffectiveOn());
        assertEquals(2024, result.items().get(2).admissionYear());
        assertEquals("Class 3", result.items().get(2).majorClass());

        var order = inOrder(access, mapper, batch);
        order.verify(access).requireOrganization(7L, org, false, at);
        order.verify(mapper).corruptOrganizationMembers(any());
        order.verify(mapper).partyMemberCount(any());
        order.verify(mapper).partyMembers(any());
        order.verify(batch).facts(ids, 7L, org);
        order.verify(batch).activeRosterIdentifiers(ids, "SCHOOL");
        verifyNoMoreInteractions(batch);
        verify(access).operations(7L, org, at);
        verify(access).canAddToAnotherOrganization(7L, org, at);
        verify(mapper, never()).experiences(any());
        verify(mapper, never()).cohort(any());
        verify(mapper, never()).admissionYear(any());
        verifyNoInteractions(persons);

        clearInvocations(batch, mapper, persons);
        when(mapper.partyMembers(any())).thenReturn(List.of());
        assertTrue(directory.members(7L, org, 11, 4, null).items().isEmpty());
        when(mapper.corruptOrganizationMembers(any())).thenReturn(1L);
        assertThrows(ContractProblemException.class, () -> directory.members(7L, org, 1, 4, null));
        verify(mapper).partyMembers(any());
        verifyNoInteractions(batch, persons);
    }

    @Test
    void onlyPristineUnverifiedIdentityCanBeRecordedFromRoster() {
        var at = LocalDateTime.of(2026, 12, 21, 0, 0);
        var context = mock(PersonReadContext.class);
        when(context.evaluatedAt()).thenReturn(at);
        var access = mock(RosterAccess.class);
        var mapper = mock(PersonMapper.class);
        var persons = mock(ManagedPersonMapper.class);
        var readers = mock(PersonFactReaders.class);
        var personAccess = mock(ManagedPersonAccess.class);
        var stageFacts = mock(PersonIdentityFacts.class);
        var corrections = new PartyPersonnelCorrections(access, mapper, personAccess, readers, persons,
                mock(ManagedPersonService.class), mock(ManagedPersonIdentifierService.class), stageFacts,
                mock(PersonCatalog.class), mock(PersonPrivateData.class));
        var profile = new ManagedPersonRows.Profile(); profile.setStatus("ACTIVE");
        when(persons.profile("p")).thenReturn(profile);
        when(access.allows(7L, "org", "MAINTAIN_PROFILE", at)).thenReturn(true);
        var local = mock(LocalMembership.class);
        when(local.presence()).thenReturn("PRESENT");
        when(readers.localMembership("p", "org", context)).thenReturn(new PersonFactReaders.LocalMembershipFact(context,
                PersonFactReaders.Outcome.KNOWN, null, local));
        when(personAccess.optionalWrite(7L, "p", at)).thenReturn(true);
        var unknown = new PersonFactReaders.IdentityFact(context, PersonFactReaders.Outcome.INDETERMINATE,
                "UNVERIFIED", null, null, null, null, null, null, null);
        when(readers.identity("p", context)).thenReturn(unknown);
        when(stageFacts.initialStageUnrecorded("p", context)).thenReturn(true);
        assertTrue(corrections.editable(7L, "org", "p", context).contains("stageId"));
        var newHead = new PartyMemberPageMapper.Facts("p", "ACTIVE", null, null, false, false,
                null, null, null, null, null, null, true);
        assertTrue(corrections.editableForList(7L, "org", newHead, true, false, unknown, context).contains("stageEffectiveOn"));
        when(stageFacts.initialStageUnrecorded("p", context)).thenReturn(false);
        assertFalse(corrections.editable(7L, "org", "p", context).contains("stageId"));
        for (String reason : List.of("DISPUTED", "SOURCE_CORRUPT", "SOURCE_UNAVAILABLE")) {
            var blocked = new PersonFactReaders.IdentityFact(context, PersonFactReaders.Outcome.INDETERMINATE,
                    reason, null, null, null, null, null, null, null);
            when(readers.identity("p", context)).thenReturn(blocked);
            assertFalse(corrections.editable(7L, "org", "p", context).contains("stageId"));
            assertFalse(corrections.editableForList(7L, "org", newHead, true, false, blocked, context).contains("stageId"));
        }
        assertFalse(corrections.editableForList(7L, "org", newHead, false, false, unknown, context).contains("stageId"));
    }

    private static PartyMemberPageMapper.Facts facts(String person, boolean self, String stage, LocalDate since) {
        return new PartyMemberPageMapper.Facts(person, "ACTIVE", "Class 3", 2024, self, false,
                stage, since, null, null, null, null, false);
    }
}
