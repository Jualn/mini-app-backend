package cn.jualn.miniapp.module.points.service.participation;

import cn.jualn.miniapp.common.context.UserContext;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.exception.GlobalExceptionHandler;
import cn.jualn.miniapp.module.activity.api.ActivityParticipationOptions;
import cn.jualn.miniapp.module.admin.auth.service.AdminRequestAccess;
import cn.jualn.miniapp.module.admin.auth.service.AdminTokenService;
import cn.jualn.miniapp.module.points.service.access.PointsHttpAccess;
import cn.jualn.miniapp.module.authorization.model.RbacModels.Decision;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.person.api.DeliveryBinding;
import cn.jualn.miniapp.module.person.api.RegisteredMember;
import cn.jualn.miniapp.module.person.service.access.BusinessPersonCandidateReader;
import cn.jualn.miniapp.module.person.service.access.BusinessPersonCandidateReader.Candidate;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization;
import cn.jualn.miniapp.module.points.web.PointsNoStoreFilter;
import cn.jualn.miniapp.module.points.web.participation.ParticipationOptionsController;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.*;

import static cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization.Duty.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ParticipationPersonSearchTest {
    private static final long ACTOR = 9L;
    private static final LocalDateTime AT = LocalDateTime.of(2026, 12, 29, 12, 0);
    private static final String ACTIVIST = "PARTY_ACTIVIST", FULL = "FULL_PARTY_MEMBER";
    private final ObjectMapper json = new ObjectMapper();
    private final ServiceHoursAuthorization auth = mock(ServiceHoursAuthorization.class);
    private final CurrentAuthorization authorization = mock(CurrentAuthorization.class);
    private final PersonBusinessScopes people = mock(PersonBusinessScopes.class);
    private final BusinessPersonCandidateReader candidates = mock(BusinessPersonCandidateReader.class);
    private final ParticipationOptions options = new ParticipationOptions(auth, authorization, people,
            mock(ActivityParticipationOptions.class), mock(ServiceHoursMapper.class), json, candidates);
    private final Decision actor = mock(Decision.class);
    private final Map<String, Candidate> data = new HashMap<>();
    private List<String> roster = new ArrayList<>(List.of("p3", "p1", "p2", "p4"));

    @BeforeEach
    void setup() {
        when(auth.decision(ACTOR)).thenReturn(actor);
        when(actor.authorizationVersion()).thenReturn("v1");
        when(actor.catalogVersion()).thenReturn("catalog");
        when(auth.scope(actor, VOLUNTEER_COORDINATE)).thenReturn(new ServiceHoursAuthorization.Scope(false, Set.of("org")));
        when(people.now()).thenReturn(AT);
        when(people.registeredRoster("org", AT)).thenAnswer(invocation ->
                roster.stream().map(id -> new RegisteredMember(id, "member-" + id)).toList());
        when(people.registeredBusinessMemberWindow(eq("org"), eq(AT), nullable(String.class), anyList(), eq(100)))
                .thenAnswer(invocation -> {
                    String after = invocation.getArgument(2);
                    List<String> chosen = invocation.getArgument(3);
                    return roster.stream().filter(id -> chosen.isEmpty() || chosen.contains(id))
                            .filter(id -> after == null || id.compareTo(after) > 0).sorted().limit(100)
                            .map(id -> new PersonBusinessScopes.BusinessMember(id,
                                    data.containsKey(id) ? data.get(id).stageId() : null)).toList();
                });
        data.put("p1", new Candidate("p1", "Same name", ACTIVIST, "c1", 2, 2024, "class A"));
        data.put("p2", new Candidate("p2", "Same name", ACTIVIST, "c2", 3, 2025, "class B"));
        data.put("p3", new Candidate("p3", "Other", FULL, null, null, 2024, null));
        data.put("p4", new Candidate("p4", "Unknown", null, null, null, null, null));
        when(candidates.candidates(eq("org"), anyList(), eq(AT))).thenAnswer(invocation -> {
            List<PersonBusinessScopes.BusinessMember> members = invocation.getArgument(1);
            var result = new HashMap<String, Candidate>();
            for (var member : members) if (data.containsKey(member.personId()))
                result.put(member.personId(), data.get(member.personId()));
            return result;
        });
    }

    private ObjectNode request(String purpose) {
        return json.createObjectNode().put("dutyCode", "VOLUNTEER_COORDINATE").put("purpose", purpose)
                .put("organizationId", "org").put("category", "VOLUNTEERING");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> items(Map<String, Object> response) {
        return (List<Map<String, Object>>)response.get("items");
    }

    private static List<Object> ids(Map<String, Object> response) {
        return items(response).stream().map(row -> row.get("id")).toList();
    }

    @Test
    void filtersAreCombinedBeforePagingAndCursorIsBoundToActorContextAndConditions() {
        var body = request("PERSON").put("limit", 1);
        body.putArray("stageIds").add(FULL).add(ACTIVIST);
        body.putArray("admissionYears").add(2024);
        var first = options.searchPersons(ACTOR, body);
        assertEquals(List.of("p1"), ids(first));
        String cursor = (String)first.get("nextCursor");
        assertNotNull(cursor);
        // Insert before existing position, remove earlier item, and rename current person. No duplicate or offset drift.
        roster = List.of("p0", "p2", "p3", "p4");
        data.put("p0", new Candidate("p0", "A new member", FULL, null, null, 2024, null));
        body.put("cursor", cursor);
        // Canonical order-insensitive filters
        body.putArray("stageIds").add(ACTIVIST).add(FULL);
        var next = options.searchPersons(ACTOR, body);
        assertEquals(List.of("p3"), ids(next));
        assertNull(next.get("nextCursor"));
        body.putArray("admissionYears").add(2025);
        assertEquals("/problems/invalid-cursor", assertThrows(ContractProblemException.class,
                () -> options.searchPersons(ACTOR, body)).getType());
        body.putArray("admissionYears").add(2024);
        when(actor.authorizationVersion()).thenReturn("v2");
        assertEquals("/problems/invalid-cursor", assertThrows(ContractProblemException.class,
                () -> options.searchPersons(ACTOR, body)).getType());
    }

    @Test
    void scansBoundedWindowsUntilEnoughMatchingPeopleWithoutFullRosterMaterialization() {
        roster = new ArrayList<>();
        for (int i=0; i<205; i++) {
            String id = "z" + String.format("%03d", i); roster.add(id);
            data.put(id, new Candidate(id, i >= 198 ? "Match" : "No", null,null,null,null,null));
        }
        var body = request("PERSON").put("q", "Match").put("limit", 3);
        var page = options.searchPersons(ACTOR, body);
        assertEquals(List.of("z198","z199","z200"), ids(page));
        assertNotNull(page.get("nextCursor"));
        verify(people).registeredBusinessMemberWindow("org",AT,null,List.of(),100);
        verify(people).registeredBusinessMemberWindow("org",AT,"z099",List.of(),100);
        verify(people).registeredBusinessMemberWindow("org",AT,"z199",List.of(),100);
        verify(people,never()).registeredRoster(anyString(),any());
    }

    @Test
    void exactVerifiedStudentLookupPreservesLeadingZeroAndDoesNotDiscloseIdentifier() {
        when(candidates.matchingStudentPerson("001234")).thenReturn("p2");
        var body = request("PERSON").put("q", " 001234 ").put("searchBy", "NAME_OR_STUDENT_NUMBER").put("limit", 1);
        var result = options.searchPersons(ACTOR, body);
        assertEquals(List.of("p2"), ids(result));
        assertFalse(result.toString().contains("001234"));
        assertEquals(Map.of("stageId", ACTIVIST, "cohort", Map.of("cohortId", "c2", "number", 3),
                "admissionYear", 2025, "majorClass", "class B"), items(result).get(0).get("personDetails"));
        body.put("q", "Same name");
        var named = options.searchPersons(ACTOR, body);
        assertEquals(List.of("p1"), ids(named));
        assertFalse(new String(Base64.getUrlDecoder().decode((String)named.get("nextCursor")),
                StandardCharsets.UTF_8).contains("Same name"));
        body.put("q", "outside");
        when(candidates.matchingStudentPerson("outside")).thenReturn("unrelated");
        assertTrue(items(options.searchPersons(ACTOR, body)).isEmpty());
    }

    @Test
    void cohortFilterAndLegacyGetKeepDistinctShapes() {
        var body = request("PERSON");
        body.putArray("stageIds").add(ACTIVIST);
        body.putArray("cohortIds").add("c1").add("c2").add("other-org");
        body.putArray("admissionYears").add(2024);
        assertEquals(List.of("p1"), ids(options.searchPersons(ACTOR, body)));
        body.putArray("stageIds").add(FULL);
        assertTrue(items(options.searchPersons(ACTOR, body)).isEmpty());
        when(people.personNames(anyList())).thenReturn(Map.of(
                "p1","Same name","p2","Same name","p3","Other","p4","Unknown"));
        var old = options.list(ACTOR,"VOLUNTEER_COORDINATE","PERSON","org",null,
                "VOLUNTEERING","Same",null,50,null,null);
        assertEquals(Set.of("p1","p2"), new HashSet<>(ids(old)));
        for (var item : items(old)) assertEquals(Set.of("purpose","id","displayName"), item.keySet());
    }

    @Test
    void explicitIdsAreScopedAndIndependentOfBrowseWithMandatoryEmptyDetails() {
        var body = request("PERSON");
        body.putArray("personIds").add("outside").add("p4");
        var result = options.searchPersons(ACTOR, body);
        assertEquals(List.of("p4"), ids(result));
        assertEquals(Map.of(), items(result).get(0).get("personDetails"));
        verify(people).registeredBusinessMemberWindow("org",AT,null,List.of("outside","p4"),100);
        verify(people, never()).registeredRoster(anyString(),any());
        body.put("q", "p4");
        assertEquals(400, assertThrows(ContractProblemException.class, () -> options.searchPersons(ACTOR, body)).getStatus().value());
        body.remove("q");
        body.put("organizationId", "other");
        when(auth.scope(actor, VOLUNTEER_COORDINATE)).thenReturn(new ServiceHoursAuthorization.Scope(false, Set.of("org")));
        assertEquals(404, assertThrows(ContractProblemException.class, () -> options.searchPersons(ACTOR, body)).getStatus().value());
        verify(people, never()).registeredRoster(eq("other"), any());
    }

    @Test
    void inactiveTargetIsNotFoundAndDependencyFailureDoesNotBecomeAnEmptyPage() {
        doThrow(cn.jualn.miniapp.module.person.PersonProblems.conflict()).when(people).requireOrganization("org");
        assertEquals(404, assertThrows(ContractProblemException.class,
                () -> options.searchPersons(ACTOR, request("PERSON"))).getStatus().value());
        doNothing().when(people).requireOrganization("org");
        when(candidates.candidates(eq("org"), anyList(), eq(AT)))
                .thenThrow(cn.jualn.miniapp.module.person.PersonProblems.unavailable());
        assertEquals(503, assertThrows(ContractProblemException.class,
                () -> options.searchPersons(ACTOR, request("PERSON"))).getStatus().value());
    }

    @Test
    void attendanceAndCoordinatorUseDistinctExistingQualificationBoundaries() {
        when(people.deliveryBindings(anyList())).thenReturn(Map.of(
                "p1", new DeliveryBinding("ACTIVE", 10L, "b1"),
                "p2", new DeliveryBinding("ACTIVE", 11L, "b2"),
                "p3", new DeliveryBinding("VERIFICATION_REQUIRED", null, null)));
        assertEquals(List.of("p1", "p2"), ids(options.searchPersons(ACTOR, request("ATTENDANCE"))));
        Decision coordinator = mock(Decision.class);
        when(coordinator.accountEligible()).thenReturn(true);
        when(authorization.selectedManagementDirectory(List.of(10L, 11L))).thenReturn(Map.of(11L, coordinator));
        when(auth.availableScope(coordinator, VOLUNTEER_COORDINATE)).thenReturn(new ServiceHoursAuthorization.Scope(false, Set.of("org")));
        assertEquals(List.of("p2"), ids(options.searchPersons(ACTOR, request("RESPONSIBLE"))));
        assertEquals(403, assertThrows(ContractProblemException.class, () ->
                options.searchPersons(ACTOR, request("ATTENDANCE").put("category", "DUTY_SERVICE"))).getStatus().value());
    }

    @Test
    void ingressDependencyFailureUsesDeclared503OnlyForTheNewPost() {
        var tokens = mock(AdminTokenService.class);
        when(tokens.requireAuthenticatedSession()).thenThrow(cn.jualn.miniapp.module.person.PersonProblems.unavailable());
        String path = "/v1/admin/participation/options";
        assertEquals("/problems/service-unavailable", assertThrows(ContractProblemException.class,
                () -> PointsHttpAccess.authenticate(tokens,path,"POST")).getType());
        assertEquals("/problems/points-dependency-unavailable", assertThrows(ContractProblemException.class,
                () -> PointsHttpAccess.authenticate(tokens,path,"GET")).getType());
    }

    @Test
    void httpBodyValidationNoStoreAndNoSecretEcho() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new ParticipationOptionsController(options))
                .setControllerAdvice(new GlobalExceptionHandler()).addFilters(new PointsNoStoreFilter()).build();
        UserContext.setUserId(ACTOR);
        try {
            var body = request("PERSON").put("q", "001234").put("searchBy", "NAME_OR_STUDENT_NUMBER");
            when(candidates.matchingStudentPerson("001234")).thenReturn("p2");
            mvc.perform(post("/v1/admin/participation/options").with(r -> {AdminRequestAccess.authenticated(r, ACTOR); return r;})
                    .contentType("application/json").content(body.toString()))
                    .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                    .andExpect(jsonPath("$.items[0].id").value("p2"))
                    .andExpect(jsonPath("$.items[0].personDetails.majorClass").value("class B"))
                    .andExpect(result -> assertFalse(result.getResponse().getContentAsString().contains("001234")));
            body.put("001234", "bad");
            mvc.perform(post("/v1/admin/participation/options").with(r -> {AdminRequestAccess.authenticated(r, ACTOR); return r;})
                    .contentType("application/json").content(body.toString()))
                    .andExpect(status().isBadRequest()).andExpect(header().string("Cache-Control", "no-store"))
                    .andExpect(result -> assertFalse(result.getResponse().getContentAsString().contains("001234")));
            mvc.perform(post("/v1/admin/participation/options").contentType("application/json").content(request("PERSON").toString()))
                    .andExpect(status().isUnauthorized()).andExpect(header().string("Cache-Control", "no-store"));
            doThrow(cn.jualn.miniapp.module.person.PersonProblems.unavailable())
                    .when(candidates).matchingStudentPerson("001234");
            body.remove("001234");
            mvc.perform(post("/v1/admin/participation/options").with(r -> {AdminRequestAccess.authenticated(r, ACTOR); return r;})
                            .contentType("application/json").content(body.toString()))
                    .andExpect(status().isServiceUnavailable()).andExpect(header().string("Cache-Control","no-store"))
                    .andExpect(jsonPath("$.type").value("/problems/service-unavailable"))
                    .andExpect(result -> assertFalse(result.getResponse().getContentAsString().contains("001234")));
        } finally { UserContext.clear(); }
    }
}
