package cn.jualn.miniapp.module.points.service.hours;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.config.JacksonConfig;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.points.mapper.DutyPlanMapper;
import cn.jualn.miniapp.module.points.mapper.DutyPlanMapper.*;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.*;
import cn.jualn.miniapp.module.points.model.PointsPage;
import cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization;
import cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization.Duty;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

import static cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization.Duty.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DutyPlanStatisticsTest {
    private static final LocalDate DATE = LocalDate.of(2026,12,23);
    private static final LocalDateTime NOW = DATE.atTime(3,0);
    private final DutyPlanMapper mapper = mock(DutyPlanMapper.class);
    private final ServiceHoursMapper store = mock(ServiceHoursMapper.class);
    private final ServiceHoursAuthorization authorization = mock(ServiceHoursAuthorization.class);
    private final DutyPlans service = new DutyPlans(mapper,store,authorization,mock(PersonBusinessScopes.class),new ObjectMapper());

    private final ObjectMapper wireJson = new JacksonConfig().objectMapper(Jackson2ObjectMapperBuilder.json());

    private JsonNode serialized(Object result) throws Exception {
        return wireJson.readTree(wireJson.writeValueAsString(result));
    }

    private static void assertNumber(JsonNode row, String field, long expected) {
        assertTrue(row.path(field).isIntegralNumber(), () -> field + " must be a JSON number: " + row);
        assertEquals(expected, row.path(field).longValue(), field);
    }

    private static final String CONFIG="""
            {"title":"Office","location":"Room","period":{"from":"2026-12-18","through":"2026-12-31"},
             "rotation":"FIXED","groups":[{"groupId":"a","name":"A","personIds":["alice"]}],
             "slots":[{"slotId":"wed","weekday":3,"startsAt":"08:30","endsAt":"09:30","groupId":"a"}],
             "attendanceRule":{"mode":"FIXED","minutes":60},"attendanceMethod":"MANUAL","attendancePersonIds":[],"credit":{"enabled":false}}
            """;
    private void setupPlan() {
        when(mapper.plan("plan",false)).thenReturn(new Plan("plan","org","item","ACTIVE",1,CONFIG,NOW));
        when(mapper.planVersion("plan")).thenReturn(1L);
        when(authorization.read(eq(7L),any(Duty[].class)))
                .thenReturn(new ServiceHoursAuthorization.Scope(false,Set.of("org")));
    }

    @Test void workloadPageOnlyReadsBoundedRowsAndCursorBindsRangeAndScope() throws Exception {
        setupPlan();
        Workload alice=new Workload("alice","Alice",4,180,1,1,1,1,35);
        Workload bob=new Workload("bob","Bob",1,60,1,0,0,0,0);
        when(mapper.workloads("plan","item","org",DATE,DATE.plusDays(1),null,null,0,2)).thenReturn(List.of(alice,bob));
        when(mapper.workloads("plan","item","org",DATE,DATE.plusDays(1),null,null,1,2)).thenReturn(List.of(bob));
        var first=service.workloads(7,"plan",DATE.toString(),DATE.plusDays(1).toString(),1,null);
        String cursor=(String)first.get("nextCursor");
        assertNotNull(cursor);
        assertEquals(1,((List<?>)first.get("items")).size());
        var firstPerson=serialized(first).path("items").get(0);
        assertEquals("alice",firstPerson.path("personId").textValue());
        assertEquals("Alice",firstPerson.path("displayName").textValue());
        assertNumber(firstPerson,"scheduledShiftCount",4);
        assertNumber(firstPerson,"scheduledMinutes",180);
        assertNumber(firstPerson,"assignedShiftCount",1);
        assertNumber(firstPerson,"absentShiftCount",1);
        assertNumber(firstPerson,"effectiveShiftCount",1);
        assertNumber(firstPerson,"revokedShiftCount",1);
        assertNumber(firstPerson,"recognizedMinutes",35);
        var last=serialized(service.workloads(7,"plan",DATE.toString(),DATE.plusDays(1).toString(),1,cursor));
        assertTrue(last.path("nextCursor").isNull());
        assertNumber(last.path("items").get(0),"recognizedMinutes",0);
        assertThrows(ContractProblemException.class,()->service.workloads(7,"plan",null,null,1,cursor));
        assertThrows(ContractProblemException.class,()->service.workloads(7,"plan",DATE.toString(),DATE.plusDays(366).toString(),1,null));
        assertThrows(ContractProblemException.class,()->service.workloads(7,"plan",null,DATE.toString(),1,null));
        when(authorization.read(eq(7L),any(Duty[].class)))
                .thenReturn(new ServiceHoursAuthorization.Scope(false,Set.of("org","other")));
        assertThrows(ContractProblemException.class,()->service.workloads(7,"plan",DATE.toString(),DATE.plusDays(1).toString(),1,cursor));
        verify(mapper).workloads("plan","item","org",DATE,DATE.plusDays(1),null,null,0,2);
        verify(mapper).workloads("plan","item","org",DATE,DATE.plusDays(1),null,null,1,2);
        verifyNoInteractions(store);
    }

    @Test void workloadsCursorBindsSortSearchAndVersionAndReadRechecksVersion() {
        setupPlan();
        var firstRow=new Workload("a","A%_1",2,90,2,0,0,0,0);
        var secondRow=new Workload("b","B%_2",1,60,1,0,0,0,0);
        when(mapper.workloads("plan","item","org",null,null,"%_","-scheduledShiftCount",0,2))
                .thenReturn(List.of(firstRow,secondRow));
        var first=service.workloads(7,"plan",null,null,"%_","-scheduledShiftCount",1,null);
        var cursor=(String)first.get("nextCursor");
        assertNotNull(cursor);
        assertEquals("/problems/invalid-cursor",assertThrows(ContractProblemException.class,
                ()->service.workloads(7,"plan",null,null,"%_","scheduledShiftCount",1,cursor)).getType());
        assertEquals("/problems/invalid-cursor",assertThrows(ContractProblemException.class,
                ()->service.workloads(7,"plan",null,null,"%", "-scheduledShiftCount",1,cursor)).getType());
        when(mapper.plan("plan",false)).thenReturn(new Plan("plan","org","item","ACTIVE",2,CONFIG,NOW));
        assertEquals("/problems/invalid-cursor",assertThrows(ContractProblemException.class,
                ()->service.workloads(7,"plan",null,null,"%_","-scheduledShiftCount",1,cursor)).getType());
        assertEquals(400,assertThrows(ContractProblemException.class,
                ()->service.workloads(7,"plan",null,null,"",null,1,null)).getStatus().value());
        assertEquals(400,assertThrows(ContractProblemException.class,
                ()->service.workloads(7,"plan",null,null,null,"personId",1,null)).getStatus().value());
        when(mapper.plan("plan",false)).thenReturn(new Plan("plan","org","item","ACTIVE",1,CONFIG,NOW));
        when(mapper.planVersion("plan")).thenReturn(2L);
        assertEquals("/problems/service-stale-version",assertThrows(ContractProblemException.class,
                ()->service.workloads(7,"plan",null,null,"%_","-scheduledShiftCount",1,null)).getType());
        assertEquals("/problems/service-stale-version",assertThrows(ContractProblemException.class,
                ()->service.recognitionSummary(7,"plan",null,null)).getType());
    }

    private static OccurrenceRead occurrence(String slot,String recognition,String status,LocalDate date,LocalDateTime start) {
        return new OccurrenceRead("plan",date,slot,start,start.plusHours(1),"Room","A","[]",status,null,
                "session-"+slot,false,recognition);
    }

    @Test void occurrenceLiveRecognitionFilterUsesKeysetAndRejectsStaleVersion() {
        setupPlan();
        when(store.now()).thenReturn(NOW);
        var firstRow=occurrence("a","PENDING","SCHEDULED",DATE.minusDays(1),NOW.minusDays(1));
        var nextRow=occurrence("b","PENDING","SCHEDULED",DATE.minusDays(1),NOW.minusDays(1));
        var cutoff=ServiceSchedule.recognitionOverdueThrough(DATE,3);
        when(mapper.occurrencePage("plan","item","org",null,null,"PENDING",NOW,cutoff,null,null,null,2))
                .thenReturn(List.of(firstRow,nextRow));
        when(mapper.occurrencePage("plan","item","org",null,null,"PENDING",NOW,cutoff,
                firstRow.date(),firstRow.startsAt(),"a",2)).thenReturn(List.of(nextRow));
        var first=service.occurrences(7,"plan",null,null,"PENDING",1,null);
        var rendered=(Map<?,?>)((List<?>)first.get("items")).get(0);
        assertEquals("PENDING",rendered.get("recognitionStatus"));
        assertEquals(ServiceSchedule.recognitionDueOn(firstRow.date(),3).toString(),rendered.get("recognitionDueOn"));
        String cursor=(String)first.get("nextCursor");
        assertNotNull(cursor);
        // If 'a' is now completed/deleted from this live filter, seek after its stable key rather than offset 1.
        var second=service.occurrences(7,"plan",null,null,"PENDING",1,cursor);
        assertEquals("b",((Map<?,?>)((List<?>)second.get("items")).get(0)).get("slotId"));
        assertNull(second.get("nextCursor"));
        assertEquals("/problems/invalid-cursor",assertThrows(ContractProblemException.class,
                ()->service.occurrences(7,"plan",null,null,"OVERDUE",1,cursor)).getType());
        when(mapper.plan("plan",false)).thenReturn(new Plan("plan","org","item","ACTIVE",2,CONFIG,NOW));
        assertEquals("/problems/invalid-cursor",assertThrows(ContractProblemException.class,
                ()->service.occurrences(7,"plan",null,null,"PENDING",1,cursor)).getType());
        when(mapper.plan("plan",false)).thenReturn(new Plan("plan","org","item","ACTIVE",1,CONFIG,NOW));
        when(mapper.planVersion("plan")).thenReturn(2L);
        assertEquals("/problems/service-stale-version",assertThrows(ContractProblemException.class,
                ()->service.occurrences(7,"plan",null,null,"PENDING",1,null)).getType());
        when(mapper.planVersion("plan")).thenReturn(1L);
        var cancelled=occurrence("c",null,"CANCELLED",DATE,NOW);
        when(mapper.occurrencePage("plan","item","org",DATE,DATE.plusDays(365),null,NOW,cutoff,null,null,null,51))
                .thenReturn(List.of(cancelled));
        var ordinary=service.occurrences(7,"plan",DATE.toString(),DATE.plusDays(365).toString(),50,null);
        var cancelledView=(Map<?,?>)((List<?>)ordinary.get("items")).get(0);
        assertFalse(cancelledView.containsKey("recognitionStatus"));
        assertFalse(cancelledView.containsKey("recognitionDueOn"));
    }

    @Test void plannedAndLegacySessionDetailAndListUseSameRecognitionRule() {
        var schedule=new ServiceSchedule(store,authorization,mock(PersonBusinessScopes.class),
                mock(cn.jualn.miniapp.module.activity.service.participation.ActivityServiceAttendanceAccess.class),new ObjectMapper());
        when(store.item("item",false)).thenReturn(new Item("item","org","DUTY_SERVICE","Office",null,"ACTIVE",NOW));
        when(authorization.read(eq(7L),any(Duty[].class)))
                .thenReturn(new ServiceHoursAuthorization.Scope(false,Set.of("org")));
        var future=new Session("future","item","Shift",DATE,DATE,null,"FIXED",60,null,null,"ACTIVE");
        var ended=new Session("ended","item","Shift",DATE,DATE,null,"FIXED",60,null,null,"ACTIVE");
        var legacy=new Session("legacy","item","Legacy",DATE,DATE,null,"FIXED",60,null,null,"ACTIVE");
        var cancelled=new Session("cancelled","item","Cancelled",DATE,DATE,null,"FIXED",60,null,null,"CANCELLED");
        when(authorization.availableScope(any(),any(Duty[].class))).thenReturn(new ServiceHoursAuthorization.Scope(false,Set.of()));
        when(store.sessions("item",0,51)).thenReturn(List.of(future,ended,legacy,cancelled));
        when(store.sessionRecognitionFacts(List.of("future","ended","legacy"))).thenReturn(List.of(
                new SessionRecognitionFact("future",NOW.plusSeconds(1),false),
                new SessionRecognitionFact("ended",NOW,true),
                new SessionRecognitionFact("legacy",null,false)));
        when(store.session("future",false)).thenReturn(future);
        when(store.sessionRecognitionFacts(List.of("future"))).thenReturn(List.of(
                new SessionRecognitionFact("future",NOW.plusSeconds(1),false)));
        when(store.now()).thenReturn(NOW);
        var rows=(List<?>)schedule.sessions(7,"item",50,null).get("items");
        assertEquals("NOT_ENDED",((Map<?,?>)rows.get(0)).get("recognitionStatus"));
        assertEquals("PENDING",((Map<?,?>)rows.get(1)).get("recognitionStatus"));
        assertEquals("COMPLETED",((Map<?,?>)rows.get(2)).get("recognitionStatus"));
        assertFalse(((Map<?,?>)rows.get(3)).containsKey("recognitionStatus"));
        assertEquals("NOT_ENDED",schedule.session(7,"future").get("recognitionStatus"));
        verify(store).sessionRecognitionFacts(List.of("future","ended","legacy"));
        verify(store).sessionRecognitionFacts(List.of("future"));
        verify(store,never()).pendingRecognition(anyString());
        verify(store,never()).dutySchedule(anyString());
    }

    @Test void inverseWorkdayCutoffMatchesForwardRuleAcrossWeekendsAndYearBoundary() {
        for(int day=0;day<20;day++) {
            LocalDate today=LocalDate.of(2026,12,23).plusDays(day);
            for(int workdays=0;workdays<10;workdays++) {
                LocalDate cutoff=ServiceSchedule.recognitionOverdueThrough(today,workdays);
                for(int relative=-2;relative<=2;relative++) {
                    LocalDate serviceDate=cutoff.plusDays(relative);
                    assertEquals(!serviceDate.isAfter(cutoff),today.isAfter(ServiceSchedule.recognitionDueOn(serviceDate,workdays)));
                }
            }
        }
    }

    @Test void recognitionUsesExactEndAndCurrentMinimumDeadlineWithoutPerSessionReads() throws Exception {
        setupPlan();
        when(store.now()).thenReturn(NOW);
        when(store.credit("item")).thenReturn("{\"revisions\":[{\"revisionId\":\"r1\"},{\"revisionId\":\"r2\"}]}");
        when(store.creditRule("r1")).thenReturn(new CreditRule("p1","r1","org","A",DATE,
                "{\"settings\":{\"recognitionWorkdays\":4}}","ACTIVE"));
        when(store.creditRule("r2")).thenReturn(new CreditRule("p2","r2","org","B",DATE,
                "{\"settings\":{\"recognitionWorkdays\":2}}","ACTIVE"));
        when(mapper.recognitionSessions("plan","item","org",null,null)).thenReturn(List.of(
                new RecognitionSession(DATE,NOW.plusMinutes(1),2,0,0,0,0),
                new RecognitionSession(DATE,NOW,1,1,0,0,0),
                new RecognitionSession(DATE.minusDays(5),NOW.minusDays(5),1,0,1,1,42),
                new RecognitionSession(DATE.minusDays(1),NOW.minusDays(1),0,0,1,0,55),
                new RecognitionSession(DATE.minusDays(1),NOW.minusDays(1),0,0,0,0,0)));
        var result=serialized(service.recognitionSummary(7,"plan",null,null));
        assertNumber(result,"scheduledSessionCount",5);
        assertNumber(result,"notEndedSessionCount",1);
        assertNumber(result,"pendingSessionCount",1);
        assertNumber(result,"overdueSessionCount",1); // Friday 18 + two working days = Tuesday 22.
        assertNumber(result,"completedSessionCount",2);
        assertNumber(result,"assignedParticipantCount",4);
        assertNumber(result,"absentParticipantCount",1);
        assertNumber(result,"effectiveParticipantCount",2);
        assertNumber(result,"revokedParticipantCount",1);
        assertNumber(result,"recognizedMinutes",97);
        verify(mapper).recognitionSessions("plan","item","org",null,null);
        verify(store).credit("item");verify(store).creditRule("r1");verify(store).creditRule("r2");verify(store).now();
        verifyNoMoreInteractions(store);
    }

    @Test void numericAggregatesPreserveInt64AndEmptySummaryOnActualWire() throws Exception {
        setupPlan();
        // Synthetic large int64 fixture prevents a narrowing cast from silently truncating totals.
        long largeMinutes = (long) Integer.MAX_VALUE + 1;
        when(mapper.workloads("plan","item","org",null,null,null,null,0,51)).thenReturn(List.of(
                new Workload("9007199254740993","Alice",1,60,0,0,1,0,largeMinutes)));
        var workload=serialized(service.workloads(7,"plan",null,null,50,null)).path("items").get(0);
        assertEquals("9007199254740993",workload.path("personId").textValue());
        assertNumber(workload,"recognizedMinutes",largeMinutes);
        when(store.now()).thenReturn(NOW);
        when(mapper.recognitionSessions("plan","item","org",null,null)).thenReturn(List.of(
                new RecognitionSession(DATE,NOW,0,0,1,0,largeMinutes)));
        assertNumber(serialized(service.recognitionSummary(7,"plan",null,null)),"recognizedMinutes",largeMinutes);
        when(mapper.recognitionSessions("plan","item","org",null,null)).thenReturn(List.of());
        var empty=serialized(service.recognitionSummary(7,"plan",null,null));
        for(var field:List.of("scheduledSessionCount","notEndedSessionCount","pendingSessionCount","overdueSessionCount",
                "completedSessionCount","assignedParticipantCount","absentParticipantCount","effectiveParticipantCount",
                "revokedParticipantCount","recognizedMinutes")) assertNumber(empty,field,0);
        assertEquals("9007199254740993",serialized(Map.of("id",9007199254740993L)).path("id").textValue());
    }

    @Test void recordItemQueryUsesActualCategoryAndExactOrganizationAndPreservesLegacyCursor() {
        var records=new ServiceRecordQueries(store,authorization);
        var item=new Item("item","org","DUTY_SERVICE","Office",null,"ACTIVE",NOW);
        when(store.item("item",false)).thenReturn(item);
        when(authorization.read(eq(7L),any(Duty[].class)))
                .thenReturn(new ServiceHoursAuthorization.Scope(false,Set.of("org")));
        var row=new Recognition("r","session","person","item","Office","Name","org","DUTY_SERVICE",
                DATE,DATE,null,"MANUAL","EFFECTIVE",60,1,"1",NOW);
        when(store.records(any(RecordFilter.class),eq(0),eq(2))).thenReturn(List.of(row,row));
        var first=records.records(7,true,null,"person",null,"item",null,null,null,null,1,null);
        assertNotNull(first.nextCursor());
        verify(authorization).read(7L,SERVICE_HOURS_RECOGNIZE,SERVICE_RECORD_CORRECT,SERVICE_RECORD_IMPORT,
                POINTS_HOURS_REPORT,DUTY_COORDINATE);
        verify(store).records(new RecordFilter(Set.of("org"),"person",null,null,null,null,null,"item"),0,2);
        assertThrows(ContractProblemException.class,()->records.records(7,true,null,"person",null,null,null,null,null,1,first.nextCursor()));
        var expected=PointsPage.page("service-records-true",7,1,null,null,"person",null,null,null,null,null)
                .fromWindow(List.of(row,row)).nextCursor();
        assertEquals(expected,records.records(7,true,null,"person",null,null,null,null,null,1,null).nextCursor());
        when(store.records(new RecordFilter(Set.of(),"person","other-session","VOLUNTEERING",DATE,DATE,null,"item"),0,2))
                .thenReturn(List.of());
        assertTrue(records.records(7,true,"other-org","person","other-session","item","VOLUNTEERING",
                DATE,DATE,null,1,null).items().isEmpty());
        when(authorization.read(eq(7L),any(Duty[].class)))
                .thenReturn(new ServiceHoursAuthorization.Scope(false,Set.of("other-org")));
        assertEquals(404,assertThrows(ContractProblemException.class,()->records.records(7,true,null,null,null,
                "item","VOLUNTEERING",null,null,null,1,null)).getStatus().value());
    }

    @Test void generatedSqlFiltersActualCurrentOccurrencesBeforeAggregationAndPagesPeople() throws Exception {
        var configuration=new Configuration();
        for(String mapperFile:List.of("DutyPlanMapper.xml","ServiceHoursMapper.xml")) {
            try(var resource=getClass().getResourceAsStream("/mapper/"+mapperFile)) {
                assertNotNull(resource);
                new XMLMapperBuilder(resource,configuration,mapperFile,configuration.getSqlFragments()).parse();
            }
        }
        var params=new HashMap<String,Object>(Map.of("planId","plan","itemId","item","organization","org","offset",0,
                "limit",21,"from",DATE,"through",DATE));
        for(String method:List.of("workloads","recognitionSessions")) {
            String sql=configuration.getMappedStatement(DutyPlanMapper.class.getName()+"."+method)
                    .getBoundSql(params).getSql().replaceAll("\\s+"," ");
            assertTrue(sql.contains("s.id=o.session_id AND s.item_id=? AND s.status='ACTIVE'"));
            assertTrue(sql.contains("i.organization_id=? AND i.category='DUTY_SERVICE'"));
            assertTrue(sql.contains("p.session_id=s.id AND p.state<>'REMOVED'"));
            assertTrue(sql.contains("r.session_id=p.session_id AND r.person_id=p.person_id"));
            assertTrue(sql.contains("p.state='EFFECTIVE' AND r.state='EFFECTIVE'"));
            assertTrue(sql.contains("o.plan_id=? AND o.status='SCHEDULED'"));
            assertTrue(sql.contains("o.service_date >= ?")&&sql.contains("o.service_date <= ?"));
            assertFalse(sql.contains("duty_plan_session"));
            if(method.equals("workloads"))
                assertTrue(sql.contains("GROUP BY p.person_id ORDER BY p.person_id LIMIT ? OFFSET ?"));
            else {
                assertTrue(sql.contains("LEFT JOIN service_participant"));
                assertTrue(sql.contains("GROUP BY s.id,o.service_date,o.ends_at"));
            }
        }
        var workload=configuration.getMappedStatement(DutyPlanMapper.class.getName()+".workloads");
        params.put("keyword","%_");params.put("sort","-scheduledShiftCount");
        String sorted=workload.getBoundSql(params).getSql().replaceAll("\\s+"," ");
        assertTrue(sorted.contains("HAVING LOCATE(?,MIN(p.display_name)) > 0"));
        assertTrue(sorted.contains("scheduled_shift_count DESC, p.person_id LIMIT ? OFFSET ?"));
        params.put("sort","scheduledShiftCount");
        assertTrue(workload.getBoundSql(params).getSql().replaceAll("\\s+"," ").contains("scheduled_shift_count ASC, p.person_id"));
        params.put("recognitionStatus","PENDING");params.put("now",NOW);params.put("overdueThrough",DATE.minusDays(5));
        params.put("afterDate",DATE);params.put("afterStarts",NOW);params.put("afterSlot","a");
        String seek=configuration.getMappedStatement(DutyPlanMapper.class.getName()+".occurrencePage")
                .getBoundSql(params).getSql().replaceAll("\\s+"," ");
        assertTrue(seek.contains("o.status='SCHEDULED'")&&seek.contains("s.status='ACTIVE'"));
        assertTrue(seek.contains("WHEN o.ends_at > ? THEN 'NOT_ENDED'"));
        assertTrue(seek.contains("WHEN o.service_date <= ? THEN 'OVERDUE'"));
        assertTrue(seek.contains("o.slot_id > ?")&&seek.contains("ORDER BY o.service_date,o.starts_at,o.slot_id LIMIT ?"));
        assertFalse(seek.contains("OFFSET"));
        assertTrue(seek.indexOf(")=?")<seek.indexOf("LIMIT ?")&&seek.contains(")=?"));
        var query=configuration.getMappedStatement(ServiceHoursMapper.class.getName()+".records");
        var filter=new RecordFilter(Set.of("org"),"person","session","DUTY_SERVICE",DATE,DATE,null,"item");
        var itemSql=query.getBoundSql(Map.of("filter",filter,"offset",0,"limit",21)).getSql().replaceAll("\\s+"," ");
        assertTrue(itemSql.contains("s.item_id = ?") && itemSql.contains("i.organization_id IN")
                && itemSql.contains("r.person_id = ?") && itemSql.contains("r.session_id = ?"));
        var legacy=new RecordFilter(Set.of("org"),"person",null,null,null,null,null);
        assertFalse(query.getBoundSql(Map.of("filter",legacy,"offset",0,"limit",21)).getSql().contains("s.item_id = ?"));
        var empty=new RecordFilter(Set.of(),null,null,null,null,null,null,"item");
        assertTrue(query.getBoundSql(Map.of("filter",empty,"offset",0,"limit",21)).getSql().contains("1 = 0"));
    }
}
