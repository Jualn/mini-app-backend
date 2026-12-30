package cn.jualn.miniapp.module.points.service.participation;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.activity.api.ActivityParticipationOptions;
import cn.jualn.miniapp.module.activity.mapper.ActivityParticipationMapper;
import cn.jualn.miniapp.module.authorization.model.RbacModels.Decision;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

import java.util.*;

import static cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization.Duty.PRACTICE_COORDINATE;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class VolunteerQueryProjectionTest {
    private static final long REGISTRATION = 9_900_000_000L;
    private final ServiceHoursAuthorization auth = mock(ServiceHoursAuthorization.class);
    private final PersonBusinessScopes people = mock(PersonBusinessScopes.class);
    private final ActivityParticipationOptions activities = mock(ActivityParticipationOptions.class);
    private final ServiceHoursMapper store = mock(ServiceHoursMapper.class);
    private final ParticipationOptions options = new ParticipationOptions(auth, mock(CurrentAuthorization.class), people,
            activities, store, new ObjectMapper(), mock(cn.jualn.miniapp.module.person.service.access.BusinessPersonCandidateReader.class));

    private void scopedActivity() {
        var decision = mock(Decision.class);
        when(auth.decision(9L)).thenReturn(decision);
        when(auth.scope(decision, PRACTICE_COORDINATE))
                .thenReturn(new ServiceHoursAuthorization.Scope(false, Set.of("org")));
        when(activities.participation(42L)).thenReturn(new ActivityParticipationOptions.Participation("org", "item"));
        when(store.practiceRoster(42L,"org","item","session")).thenReturn(true);
    }

    private Map<String,Object> list(String cursor,String keyword) {
        return options.list(9,"PRACTICE_COORDINATE","REGISTRATION","org","42","SOCIAL_PRACTICE",keyword,
                "session",1,cursor,null);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> first(Map<String, Object> response) {
        return ((List<Map<String, Object>>) response.get("items")).get(0);
    }

    @Test
    void practiceRosterUsesStableKeysetAndChecksOnlyTargetSession() {
        scopedActivity();
        var first = new ActivityParticipationOptions.Registration(REGISTRATION, 11, "person", "A%_Name");
        var next = new ActivityParticipationOptions.Registration(REGISTRATION + 1, 12, "next", "A%_Other");
        when(activities.registrationCandidates(42L, "%_", null, 2)).thenReturn(List.of(first, next));
        when(activities.registrationCandidates(42L, "%_", REGISTRATION, 2)).thenReturn(List.of(next));
        when(people.trustedBoundPersons(List.of(11L))).thenReturn(Map.of(11L, "person"));
        when(people.trustedBoundPersons(List.of(12L))).thenReturn(Map.of(12L, "next"));
        when(store.rosterRegistrations("session",List.of(REGISTRATION))).thenReturn(List.of(REGISTRATION));
        var result=list(null,"%_");
        assertEquals(true,first(result).get("assigned"));
        String cursor=(String)result.get("nextCursor");
        assertNotNull(cursor);
        assertThrows(ContractProblemException.class,()->list(cursor,"other"));
        var second=list(cursor,"%_");
        assertEquals(false,first(second).get("assigned"));
        assertNull(second.get("nextCursor"));
        verify(people,never()).trustedBoundPersons(List.of(11L,12L));
    }

    @Test
    void unverifiedBindingFailsClosed() {
        scopedActivity();
        var candidate = new ActivityParticipationOptions.Registration(REGISTRATION,11,"person","Name");
        when(activities.registrationCandidates(42L,null,null,2)).thenReturn(List.of(candidate));
        when(people.trustedBoundPersons(List.of(11L))).thenReturn(Map.of());
        assertEquals(503,assertThrows(ContractProblemException.class,()->list(null,null)).getStatus().value());
        verify(store,never()).rosterRegistrations(anyString(),anyList());
    }

    @Test
    void candidateSqlSearchAndBindingPrecedePageAndSourceFilterAppliesToWholeAuthorization() throws Exception {
        var c = new Configuration();
        parse(c, "ActivityParticipationMapper");
        parse(c, "ServiceHoursMapper");
        String candidates = c.getMappedStatement(ActivityParticipationMapper.class.getName() + ".registrationCandidates")
                .getBoundSql(Map.of("activity", 42L, "keyword", "%_", "after", REGISTRATION, "offset", 0, "limit", 2))
                .getSql().replaceAll("\\s+", " ");
        assertTrue(candidates.contains("b.active_slot=1") && candidates.contains("b.ended_at IS NULL"));
        assertTrue(candidates.contains("r.activity_id=? AND r.status=1"));
        assertTrue(candidates.contains("LOCATE(CAST(? AS BINARY), CAST(p.real_name AS BINARY))>0"));
        assertTrue(candidates.contains("r.id > ? ORDER BY r.id LIMIT ?"));
        assertFalse(candidates.contains("OFFSET"));
        var scopes = List.of(new ServiceHoursMapper.ItemScope("VOLUNTEERING", Set.of("org")),
                new ServiceHoursMapper.ItemScope("DUTY_SERVICE", Set.of("org2")));
        String items = c.getMappedStatement(ServiceHoursMapper.class.getName() + ".items")
                .getBoundSql(Map.of("scopes", scopes, "source", "OFFLINE", "offset", 0, "limit", 2))
                .getSql().replaceAll("\\s+", " ");
        assertTrue(items.contains(" OR ") && items.contains(") AND i.activity_id IS NULL ORDER BY"), items);
        String linked = c.getMappedStatement(ServiceHoursMapper.class.getName() + ".items")
                .getBoundSql(Map.of("scopes", scopes, "source", "ACTIVITY", "offset", 0, "limit", 2))
                .getSql();
        assertTrue(linked.contains("i.activity_id IS NOT NULL"));
    }

    @Test
    void activitySummaryUsesOnlyValidMainScheduleAndPreservesDatePrecision() {
        var main = cn.jualn.miniapp.module.timeline.model.TimelineFact.builder().nodeType("ACTIVITY_START")
                .startPrecision(1).startTime(java.time.LocalDate.of(2027, 1, 2).atStartOfDay()).endPrecision(0).build();
        var other = cn.jualn.miniapp.module.timeline.model.TimelineFact.builder().nodeType("REGISTRATION_END")
                .startPrecision(2).startTime(java.time.LocalDate.of(2027, 1, 1).atStartOfDay()).endPrecision(0).build();
        var authoritative = cn.jualn.miniapp.module.activity.service.query.ActivityStagePolicy.main(List.of(other, main));
        var absent = cn.jualn.miniapp.module.activity.service.query.ActivityStagePolicy.main(List.of(other));
        var items = List.of(
                cn.jualn.miniapp.module.activity.model.management.AdminActivityListItem.builder().id(1L).title("draft")
                        .publishStatus(0).lifecycleStatus(0).stageState("UNKNOWN").mainScheduleNode(authoritative).build(),
                cn.jualn.miniapp.module.activity.model.management.AdminActivityListItem.builder().id(2L).title("draft")
                        .publishStatus(0).lifecycleStatus(0).stageState("UNKNOWN").mainScheduleNode(absent).build());
        var page = cn.jualn.miniapp.module.activity.model.management.AdminActivityPage.builder().items(items).page(1).pageSize(20).totalItems(2L).build();
        var result = new cn.jualn.miniapp.module.activity.web.management.AdminActivityConverter().toPageVO(page);
        assertEquals("DATE_POINT", result.getItems().get(0).getMainSchedule().kind());
        assertEquals(java.time.LocalDate.of(2027, 1, 2), result.getItems().get(0).getMainSchedule().date());
        assertNull(result.getItems().get(1).getMainSchedule());
    }

    private void parse(Configuration c, String mapper) throws Exception {
        String resource = "mapper/" + mapper + ".xml";
        try (var input = getClass().getResourceAsStream("/" + resource)) {
            assertNotNull(input);
            new XMLMapperBuilder(input, c, resource, c.getSqlFragments()).parse();
        }
    }
}
