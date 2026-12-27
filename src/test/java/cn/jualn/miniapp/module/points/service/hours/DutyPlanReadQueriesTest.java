package cn.jualn.miniapp.module.points.service.hours;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.config.JacksonConfig;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.points.mapper.DutyPlanMapper;
import cn.jualn.miniapp.module.points.mapper.DutyPlanMapper.Plan;
import cn.jualn.miniapp.module.points.mapper.DutyPlanReadMapper;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.AttendanceSummary;
import cn.jualn.miniapp.module.points.mapper.DutyPlanReadMapper.*;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization;
import cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization.Duty;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DutyPlanReadQueriesTest {
    private static final LocalDate DAY=LocalDate.of(2026,12,24);
    private static final LocalDateTime NOW=DAY.atTime(4,0);
    private static final ServiceHoursAuthorization.Scope ALLOWED=new ServiceHoursAuthorization.Scope(false,Set.of("org"));
    private static final ServiceHoursAuthorization.Scope NONE=new ServiceHoursAuthorization.Scope(false,Set.of());
    private final DutyPlanMapper plans=mock(DutyPlanMapper.class);
    private final DutyPlanReadMapper reads=mock(DutyPlanReadMapper.class);
    private final ServiceHoursMapper store=mock(ServiceHoursMapper.class);
    private final DutyPlans dutyPlans=mock(DutyPlans.class);
    private final ServiceHoursAuthorization auth=mock(ServiceHoursAuthorization.class);
    private final PersonBusinessScopes people=mock(PersonBusinessScopes.class);
    private final DutyPlanReadQueries service=new DutyPlanReadQueries(plans,reads,store,dutyPlans,auth,people);

    private final ObjectMapper wireJson = new JacksonConfig().objectMapper(Jackson2ObjectMapperBuilder.json());

    private void plan() {
        when(plans.plan("plan",false)).thenReturn(new Plan("plan","org","item","ACTIVE",1,"{}",NOW));
        when(plans.planVersion("plan")).thenReturn(1L);
        when(auth.scope(isNull(),any(Duty[].class))).thenReturn(ALLOWED);
        when(auth.availableScope(isNull(),any(Duty[].class))).thenReturn(NONE);
        when(auth.read(eq(7L),any(Duty[].class))).thenReturn(ALLOWED);
        when(store.now()).thenReturn(NOW);
    }
    private PersonOccurrence personRow(String slot) {
        return new PersonOccurrence(DAY,slot,"session-"+slot,NOW.minusHours(2),NOW,"A","Team",null,
                "item","CHECK_IN_OUT",null,NOW.minusHours(2),NOW,"Person","PERSON_SELECTION",null,"EFFECTIVE",
                NOW.minusHours(3),NOW.minusMinutes(15),1,"record","EFFECTIVE",70,"SELF");
    }
    @SuppressWarnings("unchecked")
    private static Map<String,Object> first(Map<String,Object> page) {
        return ((List<Map<String,Object>>)page.get("items")).get(0);
    }
    @Test void personProjectionUsesActualCandidateAndHidesRecordWithoutIndependentScope() {
        plan();
        var a=personRow("a");var b=personRow("b");
        when(reads.personOccurrences("plan","item","org","person",null,null,null,null,NOW,null,null,null,2,false))
                .thenReturn(List.of(a,b));
        when(reads.personOccurrences("plan","item","org","person",null,null,null,null,NOW,DAY,a.startsAt(),"a",2,false))
                .thenReturn(List.of(b));
        var result=service.personOccurrences(7,"plan","person",null,null,null,null,1,null);
        var item=first(result);
        assertFalse(item.containsKey("recognizedMinutes"));
        assertEquals(Map.of("state","EFFECTIVE","checkInAt",a.checkIn().toInstant(java.time.ZoneOffset.UTC).toString(),
                "checkOutAt",a.checkOut().toInstant(java.time.ZoneOffset.UTC).toString(),"candidateMinutes",105),
                item.get("participation"));
        String cursor=(String)result.get("nextCursor");
        assertNotNull(cursor);
        assertEquals("b",first(service.personOccurrences(7,"plan","person",null,null,null,null,1,cursor)).get("slotId"));
        assertEquals("/problems/invalid-cursor",assertThrows(ContractProblemException.class,
                ()->service.personOccurrences(7,"plan","other",null,null,null,null,1,cursor)).getType());
        when(plans.planVersion("plan")).thenReturn(2L);
        assertEquals("/problems/service-stale-version",assertThrows(ContractProblemException.class,
                ()->service.personOccurrences(7,"plan","person",null,null,null,null,1,null)).getType());
    }
    @Test void personReadReturnsRecognizedMinutesOnlyForCurrentEffectiveRecord() {
        plan();
        when(auth.availableScope(isNull(),any(Duty[].class))).thenReturn(ALLOWED);
        when(reads.personOccurrences("plan","item","org","person",DAY,DAY,"EFFECTIVE",null,NOW,null,null,null,51,true))
                .thenReturn(List.of(personRow("a")));
        var row=first(service.personOccurrences(7,"plan","person",DAY.toString(),DAY.toString(),"EFFECTIVE",null,50,null));
        assertEquals(70,row.get("recognizedMinutes"));
        assertEquals("record",((Map<?,?>)row.get("participation")).get("recordId"));
    }
    @Test void personFilterRequiresRosterAccessBeforeAnyCrossPlanQuery() {
        plan();
        assertEquals(403,assertThrows(ContractProblemException.class,
                ()->service.crossOccurrences(7,"org",null,DAY.toString(),DAY.toString(),"person",null,null,true,50,null))
                .getStatus().value());
        assertEquals(400,assertThrows(ContractProblemException.class,
                ()->service.crossOccurrences(7,"org",null,DAY.toString(),DAY.plusDays(31).toString(),null,null,null,true,50,null))
                .getStatus().value());
        verifyNoInteractions(reads);
    }
    @Test void crossPlanKeysetKeepsPlanIdentityAndUsesPerPlanDueDateWithoutUnauthorizedDetailQuery() {
        plan();
        var a=new CrossOccurrence("plan-a","Plan A","ACTIVE",DAY,"a",NOW.minusHours(1),NOW,"Room",
                null,"[]","SCHEDULED",null,"sa",false,null,"PENDING",2,false);
        var b=new CrossOccurrence("plan-b","Plan B","ACTIVE",DAY,"a",NOW.minusHours(1),NOW,"Room",
                null,"[]","SCHEDULED",null,"sb",false,null,"PENDING",4,false);
        when(people.organizationFact("org")).thenReturn(new cn.jualn.miniapp.module.person.api.OrganizationFact("org","Org","ACTIVE"));
        when(dutyPlans.occurrenceView(any(),eq("ACTIVE"),eq(NOW))).thenAnswer(call->{
            DutyPlanMapper.Occurrence row=call.getArgument(0);
            return new LinkedHashMap<>(Map.of("slotId",row.slotId(),"sessionId",row.sessionId()));
        });
        when(reads.crossOccurrences("org",null,null,DAY,DAY,null,"PENDING",NOW,DAY,null,null,null,null,2))
                .thenReturn(List.of(a,b));
        when(reads.crossOccurrences("org",null,null,DAY,DAY,null,"PENDING",NOW,DAY,DAY,a.startsAt(),"plan-a","a",2))
                .thenReturn(List.of(b));
        var firstPage=service.crossOccurrences(7,"org",null,DAY.toString(),DAY.toString(),null,"PENDING",null,true,1,null);
        var first=first(firstPage);
        assertEquals("plan-a",first.get("planId"));
        assertEquals(ServiceSchedule.recognitionDueOn(DAY,2).toString(),first.get("recognitionDueOn"));
        assertFalse(first.containsKey("attendanceSummary"));
        var second=first(service.crossOccurrences(7,"org",null,DAY.toString(),DAY.toString(),null,"PENDING",null,true,1,
                (String)firstPage.get("nextCursor")));
        assertEquals("plan-b",second.get("planId"));
        assertEquals(ServiceSchedule.recognitionDueOn(DAY,4).toString(),second.get("recognitionDueOn"));
        verify(store,never()).attendanceSummaries(anyString(),anyList(),any());
    }


    @Test void planAttendanceOptInBatchesActualSessionsAndOmitsIrrelevantCheckFields() throws Exception {
        plan();
        when(auth.availableScope(isNull(),any(Duty[].class))).thenReturn(ALLOWED);
        var fixed=new LinkedHashMap<String,Object>(Map.of("sessionId","s1","recognitionStatus","NOT_ENDED"));
        var check=new LinkedHashMap<String,Object>(Map.of("sessionId","s2","recognitionStatus","PENDING"));
        var cancelled=new LinkedHashMap<String,Object>(Map.of("sessionId","s3","status","CANCELLED"));
        when(dutyPlans.occurrences(7,"plan",null,null,null,50,null,NOW))
                .thenReturn(Map.of("items",List.of(fixed,check,cancelled)));
        when(store.attendanceSummaries("org",List.of("s1","s2"),NOW)).thenReturn(List.of(
                new AttendanceSummary("s1","MANUAL",4,0,0,0,0,0,0,0),
                new AttendanceSummary("s2","SELF",4,2,1,1,0,3,2,2)));
        var result=service.planOccurrences(7,"plan",null,null,null,50,null);
        var items=wireJson.readTree(wireJson.writeValueAsString(result)).path("items");
        assertEquals(wireJson.readTree("""
                {"participantCount":4,"pendingRecognitionCount":0,"effectiveCount":0,"absentCount":0,"revokedCount":0}
                """),items.get(0).path("attendanceSummary"));
        assertEquals(wireJson.readTree("""
                {"participantCount":4,"pendingRecognitionCount":2,"effectiveCount":1,"absentCount":1,"revokedCount":0,
                 "checkedInCount":3,"checkedOutCount":2,"attendanceIssueCount":2}
                """),items.get(1).path("attendanceSummary"));
        assertFalse(items.get(2).has("attendanceSummary"));
        verify(store).attendanceSummaries("org",List.of("s1","s2"),NOW);
    }
    @Test void historyReadUsesOnlyStoredFactsAndStableReverseKeyset() throws Exception {
        plan();
        var summary="{\"added\":0,\"changed\":1,\"cancelled\":0,\"retained\":1}";
        when(dutyPlans.tree(summary)).thenReturn(new ObjectMapper().readTree(summary));
        var first=new ChangeHistory("z",9007199254740993L,NOW,1L,2,"EDIT",summary);
        var next=new ChangeHistory("a",8,NOW,null,1,"CREATE",summary);
        when(reads.changes("plan",null,null,2)).thenReturn(List.of(first,next));
        when(reads.changes("plan",NOW,"z",2)).thenReturn(List.of(next));
        var result=service.changes(7,"plan",1,null);
        assertEquals("z",first(result).get("changeId"));
        assertEquals("9007199254740993",first(result).get("actorUserId"));
        var serializedHistory=wireJson.readTree(wireJson.writeValueAsString(result)).path("items").get(0);
        assertEquals("9007199254740993",serializedHistory.path("actorUserId").textValue());
        assertEquals("2",serializedHistory.path("version").textValue());
        assertEquals("1",serializedHistory.path("previousVersion").textValue());
        assertTrue(serializedHistory.path("added").isIntegralNumber());
        assertFalse(first(result).containsKey("actorDisplayName"));
        assertEquals("1",first(result).get("previousVersion"));
        var second=service.changes(7,"plan",1,(String)result.get("nextCursor"));
        assertFalse(first(second).containsKey("previousVersion"));
        assertNull(second.get("nextCursor"));
    }

    @Test void boundSqlScopesBeforePagingAndUsesOnlyCurrentPhysicalFacts() throws Exception {
        var configuration=new Configuration();
        for(String file:List.of("ServiceHoursMapper.xml","DutyPlanReadMapper.xml"))
        try(var resource=getClass().getResourceAsStream("/mapper/"+file)) {
            assertNotNull(resource);
            new XMLMapperBuilder(resource,configuration,file,configuration.getSqlFragments()).parse();
        }
        var params=new HashMap<String,Object>(Map.of("organization","org","planId","plan","itemId","item","personId","person",
                "from",DAY,"through",DAY,"now",NOW,"today",DAY,"limit",51));
        params.put("participationState","ASSIGNED");params.put("attendanceIssue","MISSING_CHECK_OUT");
        params.put("recordReadable",false);params.put("afterDate",DAY);params.put("afterStarts",NOW);params.put("afterSlot","a");
        var person=sql(configuration,"personOccurrences",params);
        assertTrue(person.contains("p.person_id=? AND p.state<>'REMOVED'"));
        assertTrue(person.contains("s.status='ACTIVE'")&&person.contains("o.status='SCHEDULED'"));
        assertTrue(person.contains("INTERVAL 15 MINUTE")&&person.contains("INTERVAL 1 MICROSECOND"));
        assertFalse(person.contains("LEFT JOIN service_record"));
        assertTrue(person.contains("o.slot_id > ?")&&person.contains("ORDER BY o.service_date,o.starts_at,o.slot_id LIMIT ?"));
        params.put("recordReadable",true);
        assertTrue(sql(configuration,"personOccurrences",params).contains("LEFT JOIN service_record"));
        params.put("afterPlan","plan");params.put("recognitionStatus","OVERDUE");params.put("status","SCHEDULED");
        var cross=sql(configuration,"crossOccurrences",params);
        assertTrue(cross.contains("d.organization_id=?")&&cross.contains("o.service_date BETWEEN ? AND ?"));
        assertTrue(cross.contains("JSON_CONTAINS(o.people,JSON_OBJECT('personId',?))"));
        assertTrue(cross.contains("recognition_status=?")&&cross.contains("ORDER BY service_date,starts_at,plan_id,slot_id LIMIT ?"));
        assertFalse(cross.contains("OFFSET"));
        params.put("sessionIds",List.of("s1","s2"));
        var aggregate=sql(configuration,"attendanceSummaries",params);
        assertTrue(aggregate.contains("LEFT JOIN service_participant p ON p.session_id=s.id AND p.state<>'REMOVED'"));
        assertTrue(aggregate.contains("INTERVAL 15 MINUTE")&&aggregate.contains("AND p.state='ASSIGNED'"));
        assertTrue(aggregate.contains("GROUP BY s.id,s.attendance_mode"));
    }
    private static String sql(Configuration c,String method,Map<String,Object> args) {
        return c.getMappedStatement(("attendanceSummaries".equals(method)?ServiceHoursMapper.class:DutyPlanReadMapper.class).getName()+"."+method).getBoundSql(args).getSql()
                .replaceAll("\\s+"," ");
    }
}
