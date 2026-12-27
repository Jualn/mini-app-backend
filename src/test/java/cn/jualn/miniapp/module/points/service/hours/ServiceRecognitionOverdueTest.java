package cn.jualn.miniapp.module.points.service.hours;

import cn.jualn.miniapp.common.context.UserContext;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.exception.GlobalExceptionHandler;
import cn.jualn.miniapp.module.activity.service.participation.ActivityServiceAttendanceAccess;
import cn.jualn.miniapp.module.admin.auth.service.AdminRequestAccess;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.*;
import cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization;
import cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization.Duty;
import cn.jualn.miniapp.module.points.web.hours.ServiceHoursController;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Offline receipt/decision and actual admin HTTP routing evidence; real migration remains separate. */
class ServiceRecognitionOverdueTest {
    private static final long ACTOR = 7L;
    private static final LocalDate DAY = LocalDate.of(2026, 12, 25); // Friday
    private static final LocalDateTime START = DAY.atTime(1, 0);
    private static final LocalDateTime END = DAY.atTime(3, 0);
    // Three workdays after Friday is Wednesday. At UTC 16:00, Thursday in Shanghai.
    private static final LocalDateTime LAST_TIMELY = DAY.plusDays(5).atTime(15, 59);
    private static final LocalDateTime FIRST_LATE = DAY.plusDays(5).atTime(16, 0);
    private static final String REASON = "Waited for supervisor confirmation";
    private final ObjectMapper json = new ObjectMapper();
    private final ServiceHoursMapper store = mock(ServiceHoursMapper.class);
    private final ServiceHoursAuthorization authorization = mock(ServiceHoursAuthorization.class);
    private final PersonBusinessScopes people = mock(PersonBusinessScopes.class);
    private final ActivityServiceAttendanceAccess activities = mock(ActivityServiceAttendanceAccess.class);
    private final ServiceHoursService service = new ServiceHoursService(store, authorization, people, activities, json);
    private final Map<String, Participant> participants = new HashMap<>();
    private final Map<String, Command> receipts = new HashMap<>();
    private final Map<String, Recognition> recognized = new HashMap<>();

    @BeforeEach
    void fixtures() {
        configureSession("DUTY_SERVICE");
        when(store.participant(eq("session"), anyString())).thenAnswer(i -> participants.get(i.getArgument(1)));
        when(store.now()).thenReturn(FIRST_LATE);
        doAnswer(i -> {
            String key = i.getArgument(4);
            receipts.putIfAbsent(key, new Command(i.getArgument(5), null));
            return null;
        }).when(store).claim(eq(ACTOR), eq("ADMIN"), eq("recognize-participants"),
                eq("session"), anyString(), anyString());
        when(store.lockReceipt(eq(ACTOR), eq("ADMIN"), eq("recognize-participants"), eq("session"), anyString()))
                .thenAnswer(i -> receipts.get(i.getArgument(4)));
        doAnswer(i -> {
            String key = i.getArgument(4);
            receipts.put(key, new Command(receipts.get(key).fingerprint(), i.getArgument(5)));
            return null;
        }).when(store).receipt(eq(ACTOR), eq("ADMIN"), eq("recognize-participants"), eq("session"), anyString(), anyString());
        doAnswer(i -> {
            String id = i.getArgument(0);
            Participant row = i.getArgument(1);
            recognized.put(id, recognition(id, row.personId(), "EFFECTIVE"));
            return null;
        }).when(store).recognize(anyString(), any(), eq("PARTICIPATION"), nullable(Integer.class), anyString(), any());
        when(store.record(anyString())).thenAnswer(i -> recognized.get(i.getArgument(0)));
        when(store.changeParticipation(any(), anyString(), nullable(LocalDateTime.class), nullable(LocalDateTime.class)))
                .thenAnswer(i -> {
                    Participant row = i.getArgument(0);
                    String recordId = recognized.values().stream().filter(r -> r.personId().equals(row.personId()))
                            .map(Recognition::id).findFirst().orElse(null);
                    participants.put(row.personId(), new Participant(row.sessionId(), row.personId(), row.name(),
                            row.source(), row.registrationId(), i.getArgument(1), i.getArgument(2), i.getArgument(3),
                            row.version() + 1, recordId));
                    return 1;
                });
    }

    private void configureSession(String category) {
        Item item = new Item("item", "org", category, "Service", null, "ACTIVE", START);
        Session session = new Session("session", "item", "Shift", DAY, DAY, null,
                "CHECK_IN_OUT", null, START, END, "ACTIVE");
        when(store.item("item", false)).thenReturn(item);
        when(store.item("item", true)).thenReturn(item);
        when(store.session("session", false)).thenReturn(session);
        when(store.session("session", true)).thenReturn(session);
    }

    private Participant person(String id, boolean checked) {
        var row = new Participant("session", id, id, "PERSON_SELECTION", null, "ASSIGNED",
                checked ? START : null, checked ? END : null, 1, null);
        participants.put(id, row);
        return row;
    }

    private static Recognition recognition(String id, String person, String state) {
        return new Recognition(id, "session", person, "item", "Service", person, "org", "DUTY_SERVICE",
                DAY, DAY, null, "PARTICIPATION", state, "EFFECTIVE".equals(state) ? 120 : null, 1, "r1", FIRST_LATE);
    }

    private JsonNode request(String decisions, String reason) throws Exception {
        var body = json.createObjectNode().set("decisions", json.readTree(decisions));
        var value = (com.fasterxml.jackson.databind.node.ObjectNode) body;
        if (reason != null) value.put("overdueReason", reason);
        return value;
    }

    @Test
    void overdueMixedBatchKeepsIndependentEvidenceAndExactReplay() throws Exception {
        var candidate = person("candidate", true);
        var checked = person("checked", false);
        var absent = person("absent", false);
        var body = request("""
                [{"personId":"candidate","expectedVersion":"1","outcome":"CONFIRM_CANDIDATE"},
                 {"personId":"checked","expectedVersion":"1","outcome":"SET_MINUTES","minutes":30,"reason":"Individual check"},
                 {"personId":"absent","expectedVersion":"1","outcome":"ABSENT","reason":"Individual absence"}]
                """, REASON);
        var response = service.recognize(ACTOR, "session", "new", body);
        assertEquals("EFFECTIVE", response.at("/items/0/state").asText());
        assertEquals("EFFECTIVE", response.at("/items/1/state").asText());
        assertEquals("ABSENT", response.at("/items/2/state").asText());
        verify(store).revision(anyString(), eq(new Revision(1,"RECOGNIZE",ACTOR,FIRST_LATE,120,null,null,null)), eq(REASON));
        verify(store).revision(anyString(), eq(new Revision(1,"RECOGNIZE",ACTOR,FIRST_LATE,30,"Individual check",null,null)), eq(REASON));
        verify(store).absence(absent, ACTOR, FIRST_LATE, "Individual absence", REASON);
        assertEquals(response, service.recognize(ACTOR, "session", "new", body));
        verify(store,times(2)).recognize(anyString(), any(), anyString(), anyInt(), anyString(), any());
        verify(store,times(3)).changeParticipation(any(), anyString(), nullable(LocalDateTime.class), nullable(LocalDateTime.class));
        var changed = body.deepCopy();
        ((com.fasterxml.jackson.databind.node.ObjectNode) changed).put("overdueReason", "Changed reason");
        assertEquals("/problems/service-idempotency-conflict", assertThrows(ContractProblemException.class,
                () -> service.recognize(ACTOR, "session", "new", changed)).getType());
    }

    @Test
    void deadlineIsInclusiveAndOldTimelyReceiptRemainsReplayableAfterDeadline() throws Exception {
        person("candidate",true);
        var body = request("""
                [{"personId":"candidate","expectedVersion":"1","outcome":"CONFIRM_CANDIDATE"}]
                """, null);
        when(store.now()).thenReturn(LAST_TIMELY);
        var first = service.recognize(ACTOR,"session","timely",body);
        verify(store).revision(anyString(), eq(new Revision(1,"RECOGNIZE",ACTOR,LAST_TIMELY,120,null,null,null)), isNull());
        when(store.now()).thenReturn(FIRST_LATE);
        assertEquals(first,service.recognize(ACTOR,"session","timely",body));
        person("new-person",true);
        var late = request("""
                [{"personId":"new-person","expectedVersion":"1","outcome":"CONFIRM_CANDIDATE"}]
                """, null);
        var failure = assertThrows(ContractProblemException.class, () -> service.recognize(ACTOR,"session","late",late));
        assertEquals("/overdueReason", failure.getErrors().get(0).pointer());
        assertEquals("REQUIRED", failure.getErrors().get(0).code());
        verify(store,times(1)).revision(anyString(),any(),nullable(String.class));
    }

    @Test
    void absentInvalidReasonAndSocialPracticeAttendanceFollowSameDeadline() throws Exception {
        var absent = person("absent",false);
        String decisions = """
                [{"personId":"absent","expectedVersion":"1","outcome":"ABSENT","reason":"No attendance"}]
                """;
        int number = 0;
        for (String invalid : List.of(" ", "", "\u00a0", "x".repeat(2001))) {
            var bad = request(decisions, invalid);
            String key = "bad-"+number++;
            var problem = assertThrows(ContractProblemException.class,
                    () -> service.recognize(ACTOR,"session",key,bad));
            assertEquals("/overdueReason",problem.getErrors().get(0).pointer());
        }
        verify(store,never()).absence(any(),anyLong(),any(),anyString(),nullable(String.class));
        configureSession("SOCIAL_PRACTICE");
        person("practice",false);
        String maximum = "\uD83D\uDE42".repeat(2000);
        var body = request("""
                [{"personId":"practice","expectedVersion":"1","outcome":"CONFIRM_ATTENDANCE","reason":"Witness"}]
                """, maximum);
        assertEquals("EFFECTIVE",service.recognize(ACTOR,"session","practice",body).at("/items/0/state").asText());
        verify(store).revision(anyString(),eq(new Revision(1,"RECOGNIZE",ACTOR,FIRST_LATE,null,"Witness",null,null)),
                eq(maximum));
    }

    @Test
    void adminRecognitionRequestAcceptsReasonAndRejectsMissingReason() throws Exception {
        person("absent",false);
        var mvc = MockMvcBuilders.standaloneSetup(new ServiceHoursController(service,mock(ServiceSchedule.class),
                mock(ServiceRecordQueries.class))).setControllerAdvice(new GlobalExceptionHandler()).build();
        String decisions = """
                [{"personId":"absent","expectedVersion":"1","outcome":"ABSENT","reason":"No attendance"}]
                """;
        UserContext.setUserId(ACTOR);
        try {
            String url = "/v1/admin/service-sessions/session/participants:recognize";
            mvc.perform(post(url).with(r->{AdminRequestAccess.authenticated(r,ACTOR);return r;})
                    .header("Idempotency-Key","missing").contentType("application/json").content(request(decisions,null).toString()))
                    .andExpect(status().isBadRequest());
            mvc.perform(post(url).with(r->{AdminRequestAccess.authenticated(r,ACTOR);return r;})
                    .header("Idempotency-Key","present").contentType("application/json").content(request(decisions,REASON).toString()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].state").value("ABSENT"));
            verify(store).absence(any(),eq(ACTOR),eq(FIRST_LATE),eq("No attendance"),eq(REASON));
        } finally {
            UserContext.clear();
        }
    }

    @Test
    void shortestConfiguredRecognitionDeadlineAppliesBeforeAnyDecisionWrite() throws Exception {
        person("candidate",true);
        when(store.now()).thenReturn(DAY.plusDays(3).atTime(16,0)); // Monday midnight in Shanghai
        when(store.credit("item")).thenReturn("""
                {"revisions":[{"revisionId":"one"},{"revisionId":"two"}]}
                """);
        when(store.creditRule("one")).thenReturn(new CreditRule("plan1","one","org","Rule1",DAY,
                "{\"settings\":{\"recognitionWorkdays\":3}}","ACTIVE"));
        when(store.creditRule("two")).thenReturn(new CreditRule("plan2","two","org","Rule2",DAY,
                "{\"settings\":{\"recognitionWorkdays\":1}}","ACTIVE"));
        var body = request("""
                [{"personId":"candidate","expectedVersion":"1","outcome":"CONFIRM_CANDIDATE"}]
                """, null);
        assertEquals("REQUIRED",assertThrows(ContractProblemException.class,
                () ->service.recognize(ACTOR,"session","shortest",body)).getErrors().get(0).code());
        verify(store,never()).recognize(anyString(),any(),anyString(),nullable(Integer.class),anyString(),any());
    }

    @Test
    void currentIdentityHintsOnlyReadAuthorizedManagedDutyPage() {
        when(authorization.read(eq(ACTOR), any(Duty[].class))).thenReturn(new ServiceHoursAuthorization.Scope(false,Set.of("org")));
        var existing = person("first",true);
        var probe = person("next",false);
        when(store.participants("session",0,2)).thenReturn(List.of(existing,probe));
        when(store.session("session",false)).thenReturn(new Session("session","item","Shift",DAY,DAY,null,
                "CHECK_IN_OUT",null,START,END,"ACTIVE","SELF","DUTY_PLAN"));
        when(people.currentMemberIdentityHints("org",List.of("first"),FIRST_LATE)).thenReturn(Map.of("first","Class 2"));
        var result = json.valueToTree(service.participants(ACTOR,"session",1,null));
        assertEquals("Class 2",result.at("/items/0/identityHint").asText());
        assertEquals("first",result.at("/items/0/displayName").asText());
        assertEquals(1,result.path("items").size());
        assertTrue(result.path("nextCursor").isTextual());
        verify(people).currentMemberIdentityHints("org",List.of("first"),FIRST_LATE);
        configureSession("DUTY_SERVICE");
        assertTrue(json.valueToTree(service.participants(ACTOR,"session",1,null)).at("/items/0/identityHint").isMissingNode());
        verifyNoMoreInteractions(people);
    }

    @Test
    void adminHttpStateFilterIntersectsScopeAndBindsCursor() throws Exception {
        when(authorization.read(eq(ACTOR), any(Duty[].class)))
                .thenReturn(new ServiceHoursAuthorization.Scope(false,Set.of("org")));
        var filter = new RecordFilter(Set.of("org"),"person","session","DUTY_SERVICE",DAY,DAY,"EFFECTIVE","item");
        when(store.records(filter,0,2)).thenReturn(List.of(recognition("one","person","EFFECTIVE"),recognition("two","person","EFFECTIVE")));
        var revoked = new RecordFilter(Set.of("org"),"person","session","DUTY_SERVICE",DAY,DAY,"REVOKED","item");
        when(store.records(revoked,0,2)).thenReturn(List.of(recognition("three","person","REVOKED")));
        var records = new ServiceRecordQueries(store,authorization);
        var mvc = MockMvcBuilders.standaloneSetup(new ServiceHoursController(service,mock(ServiceSchedule.class),records))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        UserContext.setUserId(ACTOR);
        try {
            var base = "/v1/admin/points/service-records";
            var first = mvc.perform(get(base).with(r->{AdminRequestAccess.authenticated(r,ACTOR);return r;})
                    .param("itemId","item").param("organizationId","org").param("personId","person")
                    .param("sessionId","session").param("category","DUTY_SERVICE")
                    .param("from",DAY.toString()).param("through",DAY.toString()).param("state","EFFECTIVE").param("limit","1"))
                    .andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store"))
                    .andExpect(jsonPath("$.items[0].state").value("EFFECTIVE")).andReturn();
            String cursor = json.readTree(first.getResponse().getContentAsString()).path("nextCursor").asText();
            assertFalse(cursor.isBlank());
            mvc.perform(get(base).with(r->{AdminRequestAccess.authenticated(r,ACTOR);return r;})
                    .param("itemId","item").param("organizationId","org").param("personId","person")
                    .param("sessionId","session").param("category","DUTY_SERVICE")
                    .param("from",DAY.toString()).param("through",DAY.toString()).param("state","REVOKED").param("limit","1")
                    .param("cursor",cursor)).andExpect(status().isBadRequest());
            mvc.perform(get(base).with(r->{AdminRequestAccess.authenticated(r,ACTOR);return r;})
                    .param("itemId","item").param("organizationId","org").param("personId","person")
                    .param("sessionId","session").param("category","DUTY_SERVICE")
                    .param("from",DAY.toString()).param("through",DAY.toString()).param("state","REVOKED").param("limit","1"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].state").value("REVOKED"));
            mvc.perform(get(base).with(r->{AdminRequestAccess.authenticated(r,ACTOR);return r;})
                    .param("state","ABSENT")).andExpect(status().isBadRequest());
            verify(store).records(filter,0,2);
            verify(store).records(revoked,0,2);
        } finally {
            UserContext.clear();
        }
    }

    @Test
    void mapperBindsSeparateAuditFieldsAndStatePredicate() throws Exception {
        var configuration = new Configuration();
        try (var resource = getClass().getResourceAsStream("/mapper/ServiceHoursMapper.xml")) {
            assertNotNull(resource);
            new XMLMapperBuilder(resource,configuration,"ServiceHoursMapper.xml",configuration.getSqlFragments()).parse();
        }
        var namespace = ServiceHoursMapper.class.getName()+".";
        var params = Map.of("recordId","record","row",new Revision(1,"RECOGNIZE",ACTOR,FIRST_LATE,30,"Individual",null,null),
                "overdueReason",REASON);
        var revision = configuration.getMappedStatement(namespace+"revision").getBoundSql(params);
        assertTrue(revision.getSql().contains("overdue_reason"));
        assertTrue(revision.getParameterMappings().stream().anyMatch(p->p.getProperty().equals("row.reason")));
        assertTrue(revision.getParameterMappings().stream().anyMatch(p->p.getProperty().equals("overdueReason")));
        var absent = configuration.getMappedStatement(namespace+"absence").getBoundSql(Map.of(
                "row",person("absent",false),"actor",ACTOR,"time",FIRST_LATE,"reason","Individual", "overdueReason",REASON));
        assertTrue(absent.getSql().contains("absence_reason = ?"));
        assertTrue(absent.getSql().contains("overdue_reason = ?"));
        var filter = new RecordFilter(Set.of("org"),"person","session","DUTY_SERVICE",DAY,DAY,"REVOKED","item");
        var statement = configuration.getMappedStatement(namespace+"records").getBoundSql(Map.of("filter",filter,"limit",21,"offset",0));
        assertTrue(statement.getSql().contains("r.state = ?"));
        assertTrue(statement.getSql().contains("s.item_id = ?"));
        assertTrue(statement.getParameterMappings().stream().anyMatch(p->p.getProperty().equals("filter.state")));
    }
}
