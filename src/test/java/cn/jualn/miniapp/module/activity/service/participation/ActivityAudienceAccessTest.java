package cn.jualn.miniapp.module.activity.service.participation;

import cn.jualn.miniapp.common.constant.UserContext;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.activity.api.ParticipationAudience;
import cn.jualn.miniapp.module.activity.entity.Activity;
import cn.jualn.miniapp.module.activity.mapper.ActivityEnrollmentMapper;
import cn.jualn.miniapp.module.activity.mapper.ActivityMapper;
import cn.jualn.miniapp.module.activity.mapper.ActivityParticipationMapper;
import cn.jualn.miniapp.module.activity.service.notification.ActivityReminderSubjectStatus;
import cn.jualn.miniapp.module.activity.service.query.ActivityPublicAccess;
import cn.jualn.miniapp.module.activity.service.registration.ActivityRegistrationPolicyService;
import cn.jualn.miniapp.module.notify.model.NotifyType;
import cn.jualn.miniapp.module.person.bo.PersonBusinessScopeBO.Lifecycle;
import cn.jualn.miniapp.module.person.bo.PersonBusinessScopeBO.OrganizationFact;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.timeline.service.TimelineService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.http.HttpStatus;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ActivityAudienceAccessTest {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 8, 0);
    private static final ParticipationAudience ANONYMOUS = new ParticipationAudience(null, List.of());
    private static final String PERSONS = "{\"visiblePersonIds\":[\"p1\"]}";
    private static final String ORGANIZATION = "{\"visibleOrganizationId\":\"org1\"}";

    private final ActivityParticipationMapper db = mock(ActivityParticipationMapper.class);
    private final PersonBusinessScopes people = mock(PersonBusinessScopes.class);
    private final ObjectMapper json = new ObjectMapper();
    private final ActivityAudienceAccess visibility = new ActivityAudienceAccess(db, people, json);

    @Test
    void legacyAndExplicitPublicDoNotRequireAnyPersonOrMembershipEvidence() {
        assertTrue(visibility.visible(8, null));
        row("org1", "PUBLIC", "{}");
        assertTrue(visibility.visible(8, 42L));
        row(null, "PERSONS", PERSONS);
        assertFalse(visibility.visible(8, null));
        assertFalse(visibility.visible(8, 0L));
        assertEquals(ANONYMOUS, visibility.audience(null));
        verifyNoInteractions(people);
    }

    @Test
    void onlyTrustedActivePersonsContributeToBothPointAndProjectionChecks() {
        row(null, "PERSONS", PERSONS);
        assertFalse(visibility.visible(8, 42L));
        assertEquals(ANONYMOUS, visibility.audience(42L));
        when(people.trustedBoundPerson(42)).thenReturn("p1");
        assertUnavailable(() -> visibility.visible(8, 42L));
        assertUnavailable(() -> visibility.audience(42L));
        when(people.lifecycle("p1")).thenReturn(new Lifecycle("ARCHIVED"));
        assertFalse(visibility.visible(8, 42L));
        assertEquals(ANONYMOUS, visibility.audience(42L));

        activePerson();
        assertEquals(new ParticipationAudience("p1", List.of()), visibility.audience(42L));
        assertTrue(visibility.visible(8, 42L));
        row(null, "PERSONS", "{\"owner\":{\"type\":\"PLATFORM\"},\"visiblePersonIds\":[\"P1\"]}");
        assertFalse(visibility.visible(8, 42L));
        verify(people, never()).organizationFact(anyString());
    }

    @Test
    void invalidPersistedSelectorsAreNotClientErrorsOrValidPositiveEvidence() {
        activePerson();
        String tooMany = IntStream.rangeClosed(1, 1001).mapToObj(id -> "\"p" + id + "\"")
                .collect(Collectors.joining(",", "[", "]"));
        for (var value : List.of("null", "[]", "\"p1\"", "[[\"p1\"]]", "[\"p1\",null]", "[\"p1\",1]",
                "[\"p1\",{}]", "[\"p1\",\"p2\",\"p2\"]", "[\"p1\",\"\\t　\"]",
                "[\"p1\",\"" + "🌱".repeat(65) + "\"]", tooMany)) {
            row(null, "PERSONS", "{\"visiblePersonIds\":" + value + "}");
            assertUnavailable(() -> visibility.requireVisible(8, 42L));
        }
        for (String document : List.of("null", "{}", "{", "{\"visibility\":\"PUBLIC\",\"visiblePersonIds\":[\"p1\"]}",
                "{\"visiblePersonIds\":[\"p1\"],\"visibleOrganizationId\":null}",
                "{\"owner\":{\"type\":\"PLATFORM \"},\"visiblePersonIds\":[\"p1\"]}")) {
            row(null, "PERSONS", document);
            assertUnavailable(() -> visibility.visible(8, 42L));
        }
        row(null, "PERSONS", null);
        assertUnavailable(() -> visibility.visible(8, 42L));
        for (String value : List.of("null", "7", "[]", "\"  \"", "\"org2\"", "\"" + "x".repeat(129) + "\"")) {
            row("org1", "ORGANIZATION", "{\"visibleOrganizationId\":" + value + "}");
            assertUnavailable(() -> visibility.visible(8, 42L));
        }
        row("org1", "ORGANIZATION", "{\"visiblePersonIds\":[],\"visibleOrganizationId\":\"org1\"}");
        assertUnavailable(() -> visibility.visible(8, 42L));
        verify(people, never()).organizationFact(anyString());
    }

    @Test
    void organizationOwnershipAndOrganizationTargetBothRequireCurrentLocalMembership() {
        activePerson();
        row("org1", "PERSONS", PERSONS);
        assertUnavailable(() -> visibility.visible(8, 42L));
        when(people.organizationFact("org1")).thenReturn(new OrganizationFact("org1", "A", "INACTIVE"));
        assertFalse(visibility.visible(8, 42L));
        verify(people, never()).cycle("p1", "org1", NOW);
        when(people.organizationFact("org1")).thenReturn(new OrganizationFact("org1", "A", "ACTIVE"));
        assertFalse(visibility.visible(8, 42L));
        when(people.cycle("p1", "org1", NOW)).thenReturn("m1");
        when(people.positiveOrganizations("p1", NOW)).thenReturn(List.of("org1"));
        assertTrue(visibility.visible(8, 42L));
        assertEquals(new ParticipationAudience("p1", List.of("org1")), visibility.audience(42L));
        row("org1", "ORGANIZATION", ORGANIZATION);
        assertTrue(visibility.visible(8, 42L));
        row(null, "ORGANIZATION", ORGANIZATION);
        assertTrue(visibility.visible(8, 42L));

        when(people.cycle("p1", "org1", NOW)).thenThrow(new ContractProblemException(
                HttpStatus.SERVICE_UNAVAILABLE, "/problems/person-foundation-unavailable", "unknown"));
        assertUnavailable(() -> visibility.requireVisible(8, 42L));
        when(people.positiveOrganizations("p1", NOW)).thenThrow(new DataRetrievalFailureException("unknown"));
        assertUnavailable(() -> visibility.audience(42L));
    }

    @Test
    void publicReadInteractionRegistrationAndReminderRecheckTheSameScope() {
        activePerson();
        row("org1", "PERSONS", PERSONS);
        when(people.organizationFact("org1")).thenReturn(new OrganizationFact("org1", "A", "ACTIVE"));
        var activity = Activity.builder().id(8L).publishStatus(1).registrationMode(2).build();
        var activities = mock(ActivityMapper.class);
        when(activities.selectByIdNotDeleted(8L)).thenReturn(activity);
        when(activities.selectForUpdate(8L)).thenReturn(activity);
        when(activities.existsPublicById(8L)).thenReturn(true);
        var access = new ActivityPublicAccess(visibility, activities);
        var policy = new ActivityRegistrationPolicyService(visibility, mock(ActivityParticipationManagement.class),
                activities, people, json);
        var enrollments = mock(ActivityEnrollmentMapper.class);
        var reminders = new ActivityReminderSubjectStatus(visibility, activities, mock(TimelineService.class), enrollments);
        UserContext.setUserId(42L);
        try {
            assertFalse(access.isPubliclyVisible(8L));
            assertNotFound(() -> access.require(8L, false));
            assertNotFound(() -> access.require(8L, true));
            assertNotFound(() -> policy.eligibility(42, 8));
            assertFalse(reminders.isRecipient(8, 42, NotifyType.ACTIVITY_START_REMINDER, null));
            verifyNoInteractions(enrollments);

            when(people.cycle("p1", "org1", NOW)).thenReturn("m1");
            when(enrollments.isNotifyEnabledSubscriber(8L, 42L)).thenReturn(true);
            assertTrue(access.isPubliclyVisible(8L));
            access.require(8L, true);
            assertEquals("ALLOWED", policy.eligibility(42, 8).status());
            assertTrue(reminders.isRecipient(8, 42, NotifyType.ACTIVITY_START_REMINDER, null));

            row("org1", "PERSONS", "{}");
            assertUnavailable(() -> access.require(8L, true));
            assertUnavailable(() -> policy.eligibility(42, 8));
            assertUnavailable(() -> reminders.isRecipient(8, 42, NotifyType.ACTIVITY_START_REMINDER, null));
            activity.setPublishStatus(2);
            assertNotFound(() -> access.require(8L, false));
            activity.setPublishStatus(1);
            activity.setDeletedAt(NOW);
            assertNotFound(() -> policy.eligibility(42, 8));
        } finally {
            UserContext.clear();
        }
    }

    @Test
    void reminderBatchUsesCurrentSelectionAndPreciseMemberEvidenceWithoutPerUserReads() {
        var candidates = List.of(41L, 42L, 43L, 44L);
        assertEquals(candidates, visibility.visibleUsers(8, candidates));
        row("org1", "PUBLIC", "{}");
        assertEquals(candidates, visibility.visibleUsers(8, candidates));
        verifyNoInteractions(people);
        row("org1", "PERSONS", PERSONS);
        when(people.trustedActivePersons(candidates)).thenReturn(Map.of(41L, "p2", 42L, "p1", 44L, "P1"));
        when(people.now()).thenReturn(NOW);
        when(people.organizationFact("org1")).thenReturn(new OrganizationFact("org1", "A", "ACTIVE"));
        when(people.verifiedCurrentMembers("org1", List.of("p1"), NOW)).thenReturn(Set.of("p1"), Set.of());
        assertEquals(List.of(42L), visibility.visibleUsers(8, candidates));
        // The subscription is unchanged; leaving the organization still revokes the next reminder.
        assertTrue(visibility.visibleUsers(8, candidates).isEmpty());
        row(null, "ORGANIZATION", ORGANIZATION);
        when(people.verifiedCurrentMembers("org1", List.of("p2", "p1", "P1"), NOW))
                .thenReturn(Set.of("p1", "p2")).thenThrow(new DataRetrievalFailureException("unavailable"));
        assertEquals(List.of(41L, 42L), visibility.visibleUsers(8, candidates));
        assertUnavailable(() -> visibility.visibleUsers(8, candidates));
        verify(people, never()).cycle(anyString(), anyString(), any());
        verify(people, never()).trustedBoundPerson(anyLong());
        row(null, "PERSONS", "{}");
        assertUnavailable(() -> visibility.visibleUsers(8, candidates));
        assertThrows(IllegalArgumentException.class,
                () -> visibility.visibleUsers(8, java.util.stream.LongStream.rangeClosed(1, 101).boxed().toList()));
    }

    private void activePerson() {
        when(people.trustedBoundPerson(42)).thenReturn("p1");
        when(people.lifecycle("p1")).thenReturn(new Lifecycle("ACTIVE"));
        when(people.now()).thenReturn(NOW);
    }

    private void row(String organization, String type, String document) {
        when(db.management(8)).thenReturn(new ActivityParticipationMapper.Management(
                8, organization, type, document, null, "{}", null));
    }

    private static void assertNotFound(Executable action) {
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ContractProblemException.class, action).getStatus());
    }

    private static void assertUnavailable(Executable action) {
        var problem = assertThrows(ContractProblemException.class, action);
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, problem.getStatus());
        assertEquals("/problems/service-unavailable", problem.getType());
    }
}
