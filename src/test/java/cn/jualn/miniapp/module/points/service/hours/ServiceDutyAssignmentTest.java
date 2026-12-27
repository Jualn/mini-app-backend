package cn.jualn.miniapp.module.points.service.hours;

import cn.jualn.miniapp.common.context.UserContext;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.activity.service.participation.ActivityServiceAttendanceAccess;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.*;
import cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization;
import cn.jualn.miniapp.module.points.web.hours.ServiceHoursController;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ServiceDutyAssignmentTest {
    private static final LocalDate DATE = LocalDate.of(2026, 12, 23);
    private static final LocalDateTime START = DATE.atTime(1, 0);
    private static final LocalDateTime END = DATE.atTime(3, 0);
    private static final Item DUTY = new Item("item", "org", "DUTY_SERVICE", "Office", null, "ACTIVE", START);
    private static final Session SESSION = new Session("session", "item", "Morning", DATE, DATE, null,
            "FIXED", 120, null, null, "ACTIVE");
    private final ServiceHoursMapper store = mock(ServiceHoursMapper.class);
    private final ServiceHoursAuthorization authorization = mock(ServiceHoursAuthorization.class);
    private final ServiceHoursService service = new ServiceHoursService(store, authorization,
            mock(PersonBusinessScopes.class), mock(ActivityServiceAttendanceAccess.class), new ObjectMapper());

    private static AssignmentRow row(String sessionId, boolean planned, String allocation) {
        return new AssignmentRow(sessionId, "person", "Name", "PERSON_SELECTION", null, "ASSIGNED",
                null, null, 1, null, "item", "Shift", DATE, DATE, null,
                "FIXED", 120, null, null, "ACTIVE", "org", "DUTY_SERVICE",
                "Office", null, "ACTIVE", START, allocation, planned ? START : null, planned ? END : null,
                planned ? "Office" : null, null, planned?"DUTY_PLAN":"DIRECT");
    }

    @Test
    void upcomingCursorPreservesOriginalDayAndBindsFilterAndPerson() {
        when(authorization.self(7)).thenReturn("person");
        when(store.now()).thenReturn(DATE.atTime(15, 59));
        when(store.assignments("person", "UPCOMING", DATE, 0, 2))
                .thenReturn(List.of(row("one", true, null), row("two", true, null)));
        var first = service.assignments(7, 1, null, "UPCOMING");
        var cursor = (String) first.get("nextCursor");
        assertNotNull(cursor);
        var firstItem = (Map<?,?>)((List<?>) first.get("items")).get(0);
        assertEquals(Map.of("startsAt","2026-12-23T09:00:00+08:00",
                "endsAt","2026-12-23T11:00:00+08:00","location","Office"), firstItem.get("dutySchedule"));
        assertFalse(((Map<?,?>) firstItem.get("item")).containsKey("activityAllocation"));
        when(store.now()).thenReturn(DATE.atTime(16, 1)); // next Shanghai date
        when(store.assignments("person", "UPCOMING", DATE, 1, 2)).thenReturn(List.of(row("two", true, null)));
        assertNull(service.assignments(7, 1, cursor, "UPCOMING").get("nextCursor"));
        assertThrows(ContractProblemException.class, () -> service.assignments(7, 1, cursor, "HISTORY"));
        assertThrows(ContractProblemException.class, () -> service.assignments(7, 1, cursor, null));
        when(authorization.self(7)).thenReturn("other");
        assertThrows(ContractProblemException.class, () -> service.assignments(7, 1, cursor, "UPCOMING"));
        verify(store, never()).dutySchedule(anyString());
        verify(store, never()).activityAllocation(anyString());
    }

    @Test
    void missingSchedulePreservesLegacyPageAndOmitsNonPlanFields() {
        when(authorization.self(7)).thenReturn("person");
        when(store.now()).thenReturn(START);
        when(store.assignments("person", null, null, 0, 2))
                .thenReturn(List.of(row("one", false, null), row("two", false, "ASSIGN")));
        var result = service.assignments(7, 1, null, null);
        var first = (Map<?,?>)((List<?>) result.get("items")).get(0);
        assertFalse(first.containsKey("dutySchedule"));
        String cursor = (String) result.get("nextCursor");
        assertFalse(cursor.contains("."));
        when(store.assignments("person", null, null, 1, 2)).thenReturn(List.of(row("two", false, "ASSIGN")));
        var second = (Map<?,?>)((List<?>) service.assignments(7, 1, cursor, null).get("items")).get(0);
        assertEquals("ASSIGN",((Map<?,?>) second.get("item")).get("activityAllocation"));
    }

    @Test
    void planFixedRecognitionUsesScheduledEndWithoutChangingLegacyRecognition() {
        var context = new ServiceHoursService.Context(DUTY,new Session("session","item","Morning",DATE,DATE,null,
                "FIXED",120,START,END,"ACTIVE","MANUAL","DUTY_PLAN"));
        assertEquals(409, assertThrows(ContractProblemException.class, () -> service.ready(context, END.minusSeconds(1)))
                .getStatus().value());
        assertDoesNotThrow(() -> service.ready(context, END));
        assertDoesNotThrow(() -> service.ready(new ServiceHoursService.Context(DUTY,SESSION), START));
        verify(store,never()).dutySchedule(anyString());
    }

    @Test
    void planArrangementCannotBeBypassedThroughManualRosterInsertion() {
        when(store.managedDutyItem("item")).thenReturn(true);
        var context = new ServiceHoursService.Context(DUTY, SESSION);
        var failure = assertThrows(ContractProblemException.class,
                () -> service.insertManualParticipant(7, context, "person", "IMPORT"));
        assertEquals(409, failure.getStatus().value());
        verify(store, never()).insertParticipant(any(), anyLong());
    }

    @Test
    void httpAssignmentEntryReturnsScheduleAndNoStore() throws Exception {
        when(authorization.self(7)).thenReturn("person");
        when(store.now()).thenReturn(START);
        when(store.assignments("person", "UPCOMING", DATE, 0, 2)).thenReturn(List.of(row("one", true, null)));
        var mvc = MockMvcBuilders.standaloneSetup(new ServiceHoursController(service,
                mock(ServiceSchedule.class), mock(ServiceRecordQueries.class))).build();
        UserContext.setUserId(7L);
        try {
            mvc.perform(get("/v1/users/me/service-assignments").param("schedule","UPCOMING").param("limit","1"))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Cache-Control", "no-store"))
                    .andExpect(jsonPath("$.items[0].dutySchedule.location").value("Office"))
                    .andExpect(jsonPath("$.items[0].participation.personId").value("person"));
        } finally {
            UserContext.clear();
        }
    }

    @Test
    void sqlPartitionsBeforeLimitAndJoinsOneSnapshotPerAssignedRow() throws Exception {
        var configuration = new Configuration();
        try (var resource = getClass().getResourceAsStream("/mapper/ServiceHoursMapper.xml")) {
            assertNotNull(resource);
            new XMLMapperBuilder(resource, configuration, "ServiceHoursMapper.xml", configuration.getSqlFragments()).parse();
        }
        var query = configuration.getMappedStatement(ServiceHoursMapper.class.getName()+".assignments");
        var params = new java.util.HashMap<String,Object>();
        params.put("person","person");
        params.put("offset",0);
        params.put("limit",20);
        params.put("day",DATE);
        params.put("schedule","UPCOMING");
        String upcoming = query.getBoundSql(params).getSql().replaceAll("\\s+"," ");
        assertTrue(upcoming.contains("s.occurred_from >= ? AND s.status='ACTIVE' AND i.status='ACTIVE' AND p.state='ASSIGNED'"));
        assertTrue(upcoming.contains("ORDER BY s.occurred_from, s.id LIMIT"));
        assertTrue(upcoming.contains("LEFT JOIN duty_plan_session d ON d.session_id=s.id"));
        assertTrue(upcoming.contains("am.item_id=i.id AND am.activity_id=i.activity_id AND am.organization_id=i.organization_id"));
        params.put("schedule","HISTORY");
        String history = query.getBoundSql(params).getSql().replaceAll("\\s+"," ");
        assertTrue(history.replace("( ", "(").contains("AND NOT (s.occurred_from >= ?"));
        assertTrue(history.contains("ORDER BY s.occurred_from DESC, s.id DESC LIMIT"));
        params.put("schedule",null);
        String legacy = query.getBoundSql(params).getSql().replaceAll("\\s+"," ");
        assertFalse(legacy.contains("s.occurred_from >= ?"));
        assertTrue(legacy.contains("ORDER BY s.occurred_from DESC, s.id DESC LIMIT"));
    }
}
