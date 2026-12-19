package cn.jualn.miniapp.module.activity.service.registration;

import cn.jualn.miniapp.module.activity.mapper.ActivityMapper;
import cn.jualn.miniapp.module.activity.mapper.ActivityRegistrationMapper;
import cn.jualn.miniapp.module.activity.service.notification.ActivityEnrollmentService;
import cn.jualn.miniapp.module.activity.service.notification.ActivityReminderCatchUp;
import cn.jualn.miniapp.module.activity.service.query.ActivityPublicHistory;
import cn.jualn.miniapp.common.exception.GlobalExceptionHandler;
import cn.jualn.miniapp.common.web.StrongEtag;
import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.activity.api.ActivityVisibility;
import cn.jualn.miniapp.module.activity.mapper.ActivityParticipationMapper;
import cn.jualn.miniapp.module.activity.model.registration.ActivityRegistrationDetails;
import cn.jualn.miniapp.module.activity.model.registration.RegistrationVersionCondition;
import cn.jualn.miniapp.module.activity.service.participation.ActivityParticipationManagement;
import cn.jualn.miniapp.module.activity.web.registration.AdminActivityRegistrationController;
import cn.jualn.miniapp.module.activity.web.registration.AdminActivityRegistrationResourceConverter;
import cn.jualn.miniapp.module.activity.web.registration.CanonicalActivityRegistrationController;
import cn.jualn.miniapp.module.activity.web.registration.PersonalRegistrationConverter;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.points.api.ActivityServiceParticipation;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import cn.jualn.miniapp.module.activity.service.ActivityTestServices;
import cn.jualn.miniapp.common.context.UserContext;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.security.AdminStpUtil;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import org.mybatis.spring.SqlSessionTemplate;
import org.junit.jupiter.api.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.aop.framework.ProxyFactory;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static cn.jualn.miniapp.module.activity.service.registration.ActivityFormPolicy.parse;

class ActivityRegistrationDatabaseTest {
    JdbcTemplate jdbc;
    DataSourceTransactionManager transactions;
    ActivityMapper activityMapper;
    ActivityRegistrationMapper mapper;
    ActivityRegistrationService service;
    ActivityRegistrationReports reports;
    ActivityRegistrationForms forms;
    ActivityRegistrationRecords personal;
    ActivityVisibility visibility;
    ActivityParticipationMapper participationMapper;
    ActivityServiceParticipation hours;
    PersonBusinessScopes people;
    MockMvc mvc;
    String formVersion;
    String route;
    volatile java.time.LocalDateTime mainStart;
    long activityId;
    long user1;
    long user2;
    volatile java.time.LocalDateTime registrationStart;
    volatile java.time.LocalDateTime registrationEnd;
    cn.dev33.satoken.stp.StpInterface previousPermissions;
    boolean allowAdmin;
    final String schema = ActivityFormPolicyTest.SCHEMA;
    final String data = "{\"student\":\"001\"}";
    final String answers = """
            [{"fieldKey":"student","value":"001"}]
            """.strip();

    @BeforeEach void setup() throws Exception {
        String url = System.getProperty("event.test.jdbcUrl");
        Assumptions.assumeTrue(url != null, "Disposable current-schema database required");
        assertTrue(url.matches("jdbc:mysql://127[.]0[.]0[.]1:[0-9]+/[a-zA-Z0-9_]+"),
                "Only the disposable local event fixture is allowed");
        var ds = new DriverManagerDataSource(url
                + "?connectionTimeZone=Asia/Shanghai&forceConnectionTimeZoneToSession=true",
                System.getProperty("event.test.jdbcUser", "root"),
                System.getProperty("event.test.jdbcPassword", ""));
        jdbc = new JdbcTemplate(ds); transactions = new DataSourceTransactionManager(ds);
        var config = new MybatisConfiguration(); config.setMapUnderscoreToCamelCase(true);
        var factory = new MybatisSqlSessionFactoryBean(); factory.setDataSource(ds); factory.setConfiguration(config);
        factory.setGlobalConfig(new com.baomidou.mybatisplus.core.config.GlobalConfig()
                .setDbConfig(new com.baomidou.mybatisplus.core.config.GlobalConfig.DbConfig().setLogicNotDeleteValue("NULL").setLogicDeleteValue("NOW()"))
                .setMetaObjectHandler(new cn.jualn.miniapp.config.MybatisPlusConfig().metaObjectHandler(java.time.Clock.systemUTC())));
        factory.setMapperLocations(new ClassPathResource("mapper/ActivityAudienceProjection.xml"),
                new ClassPathResource("mapper/ActivityMapper.xml"), new ClassPathResource("mapper/ActivityRegistrationMapper.xml"));
        var session = new SqlSessionTemplate(factory.getObject());
        activityMapper = session.getMapper(ActivityMapper.class); mapper = session.getMapper(ActivityRegistrationMapper.class);
        wireRegistrations();
        mvc = MockMvcBuilders.standaloneSetup(
                        new CanonicalActivityRegistrationController(service, personal, new PersonalRegistrationConverter()),
                        new AdminActivityRegistrationController(service, new AdminActivityRegistrationResourceConverter(), reports))
                .defaultRequest(get("/").accept(MediaType.APPLICATION_JSON, MediaType.APPLICATION_PROBLEM_JSON))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        user1 = newUser(); user2 = newUser();
        registrationStart = null;
        registrationEnd = java.time.LocalDateTime.now(TimeConfig.BUSINESS_ZONE).plusDays(1);
        jdbc.update("INSERT INTO activity(user_id,title,summary,registration_mode,participant_mode,publish_status,lifecycle_status,form_schema,capacity,capacity_unit) VALUES(?,'form test','text',2,1,1,0,?,1,1)", user1, schema);
        activityId = jdbc.queryForObject("SELECT MAX(id) FROM activity", Long.class);
        formVersion = "activity-" + activityId + "-form-v1";
        route = "/v1/activities/" + activityId + "/registrations";
        jdbc.update("UPDATE activity SET form_version=? WHERE id=?", formVersion, activityId);
        UserContext.setUserId(user1);
        // Standalone MockMvc: identity/authorization are fixtures. Controller permission checks,
        // request conversion, registration policy, transaction proxies and registration SQL are real.
        var storage = mock(cn.dev33.satoken.context.model.SaStorage.class);
        Map<String,Object> values = new HashMap<>();
        when(storage.get(anyString())).thenAnswer(i -> values.get(i.getArgument(0)));
        when(storage.set(anyString(), any())).thenAnswer(i -> { values.put(i.getArgument(0), i.getArgument(1)); return storage; });
        when(storage.delete(anyString())).thenAnswer(i -> { values.remove(i.getArgument(0)); return storage; });
        cn.dev33.satoken.SaManager.getSaTokenContext().setContext(mock(cn.dev33.satoken.context.model.SaRequest.class), mock(cn.dev33.satoken.context.model.SaResponse.class), storage);
        previousPermissions = cn.dev33.satoken.SaManager.getStpInterface();
        cn.dev33.satoken.SaManager.setStpInterface(new cn.dev33.satoken.stp.StpInterface() {
            public List<String> getPermissionList(Object id, String type) {
                return allowAdmin && type.equals("admin")
                        ? List.of("activity:read", "activity:edit", "activity:registration:read",
                                "activity:registration:export", "activity:registration:dispose")
                        : List.of();
            }
            public List<String> getRoleList(Object id, String type) { return List.of(); }
        });
        AdminStpUtil.STP_LOGIC.switchTo(9L); allowAdmin = true;
    }
    @AfterEach void cleanup() {
        UserContext.clear();
        if (previousPermissions != null) {
            cn.dev33.satoken.SaManager.setStpInterface(previousPermissions);
            cn.dev33.satoken.SaManager.getSaTokenContext().clearContext();
        }
    }
    long newUser() {
        jdbc.update("INSERT INTO user_profile(openid) VALUES(?)", "form-test-" + UUID.randomUUID());
        return jdbc.queryForObject("SELECT MAX(id) FROM user_profile", Long.class);
    }
    private String request(String values) {
        return "{\"formVersion\":\"" + formVersion + "\",\"answers\":" + values + "}";
    }

    private void problem(RequestBuilder request, int code, String type) throws Exception {
        mvc.perform(request)
                .andExpect(status().is(code))
                .andExpect(jsonPath("$.type").value("/problems/" + type))
                .andExpect(jsonPath("$.answers").doesNotExist());
    }

    private ActivityRegistrationDetails submit() {
        return service.submitContract(activityId, formVersion, parse(answers), null, null).registration();
    }

    private RegistrationVersionCondition version(ActivityRegistrationDetails record) {
        return new RegistrationVersionCondition(record.getId(), record.getContractVersion());
    }

    private String tag(ActivityRegistrationDetails record) {
        return StrongEtag.of("activity-registration", record.getId(), record.getContractVersion());
    }

    @Test void repeatCancelRestoreAndInvalidationKeepOneRow() throws Exception {
        var body = request(answers);
        var changed = request(answers.replace("001", "002"));
        var response = mvc.perform(post(route).contentType("application/json").content(body))
                .andExpect(status().isCreated()).andExpect(header().string("Location", route + "/me"))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.activityId").value(String.valueOf(activityId)))
                .andExpect(jsonPath("$.answers[0].fieldKey").value("student"))
                .andExpect(jsonPath("$.answers[0].value").value("001"))
                .andExpect(jsonPath("$.formVersion").value(formVersion))
                .andExpect(jsonPath("$.canCancel").value(true))
                .andExpect(jsonPath("$.canModify").value(true))
                .andExpect(jsonPath("$.userId").doesNotExist()).andReturn().getResponse();
        var first = personal.getMine(activityId);
        long id = first.getId();
        assertEquals(tag(first), response.getHeader("ETag"));

        // A duplicate POST (including identical answers) is a conflict, not receipt replay.
        for (String duplicate : List.of(body, changed)) {
            problem(post(route).contentType("application/json").content(duplicate), 409, "registration-already-exists");
        }
        mvc.perform(get(route + "/me")).andExpect(status().isOk())
                .andExpect(header().string("ETag", tag(first)))
                .andExpect(jsonPath("$.registrationId").value(Long.toString(id)))
                .andExpect(jsonPath("$.answers[0].value").value("001"));

        problem(post(route + "/me:cancel"), 428, "revision-required");
        mvc.perform(post(route + "/me:cancel").header("If-Match", tag(first)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancellationOrigin").value("SELF"))
                .andExpect(jsonPath("$.cancelledAt").exists());
        var cancelled = personal.getMine(activityId);
        assertEquals(first.getContractVersion() + 1, cancelled.getContractVersion());
        mvc.perform(post(route + "/me:cancel").header("If-Match", tag(cancelled)))
                .andExpect(status().isOk()).andExpect(header().string("ETag", tag(cancelled)));
        assertEquals(0, forms.getForm(activityId).submittedCount());
        problem(post(route).contentType("application/json").content(changed), 428, "revision-required");
        problem(post(route).header("If-Match", tag(first)).contentType("application/json").content(changed),
                412, "revision-mismatch");
        problem(put(route + "/me").header("If-Match", tag(cancelled)).contentType("application/json").content(changed),
                409, "registration-state-conflict");
        mvc.perform(post(route).header("If-Match", tag(cancelled)).contentType("application/json").content(changed))
                .andExpect(status().isOk()).andExpect(header().doesNotExist("Location"))
                .andExpect(jsonPath("$.registrationId").value(Long.toString(id)))
                .andExpect(jsonPath("$.answers[0].value").value("002"))
                .andExpect(jsonPath("$.cancelledAt").doesNotExist());
        var restored = personal.getMine(activityId);
        assertEquals(cancelled.getContractVersion() + 1, restored.getContractVersion());
        assertNull(restored.getCancelledAt());
        assertEquals(1, forms.getForm(activityId).submittedCount());

        // Administrative disposal needs a reliable main start, a current permission and a version.
        mainStart = registrationEnd.plusDays(1);
        String invalidate = "/v1/admin/activities/" + activityId + "/registrations/" + id + ":invalidate";
        mvc.perform(post(invalidate).header("If-Match", tag(restored)).contentType("application/json")
                        .content("{\"reason\":\"重复信息\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.invalidation.reason").value("重复信息"));
        var invalid = personal.getMine(activityId);
        assertEquals("重复信息", service.invalidateContract(activityId, id, "保留首次原因", version(invalid)).getInvalidReason());
        assertEquals(9L, invalid.getInvalidatedBy());
        assertNotNull(invalid.getInvalidatedAt());
        problem(post(route).header("If-Match", tag(invalid)).contentType("application/json").content(body),
                409, "registration-invalidated");
        mvc.perform(get(route + "/me")).andExpect(status().isOk())
                .andExpect(header().string("ETag", tag(invalid)))
                .andExpect(jsonPath("$.registrationId").value(Long.toString(id)))
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancellationOrigin").value("ADMIN"))
                .andExpect(jsonPath("$.cancellationReason").value("重复信息"))
                .andExpect(jsonPath("$.invalidation").doesNotExist())
                .andExpect(jsonPath("$.invalidatedBy").doesNotExist());
        assertEquals(0, forms.getForm(activityId).submittedCount());
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM activity_registration WHERE activity_id=?", Integer.class, activityId));
    }

    @Test void formVersionAndFullReplacementAreCheckedEvenWhenCapacityIsFull() throws Exception {
        var body = request(answers);
        problem(post(route).contentType("application/json").content(body.replace(formVersion, "old")),
                409, "registration-form-changed");
        problem(post(route).contentType("application/json").content(request(data)), 400, "validation-error");
        problem(post(route).contentType("application/json").content(request(answers.replace("\"001\"", "null"))),
                400, "validation-error");
        var first = submit();
        var changed = request(answers.replace("001", "002"));
        problem(put(route + "/me").header("If-Match", tag(first)).contentType("application/json")
                .content(changed.replace(formVersion, "old")), 409, "registration-form-changed");
        mvc.perform(put(route + "/me").header("If-Match", tag(first)).contentType("application/json").content(changed))
                .andExpect(status().isOk()).andExpect(jsonPath("$.answers[0].value").value("002"))
                .andExpect(jsonPath("$.registrationId").value(first.getId().toString()));
        problem(put(route + "/me").header("If-Match", tag(first)).contentType("application/json").content(body),
                412, "revision-mismatch");
        assertEquals(1, forms.getForm(activityId).submittedCount());
        assertEquals(first.getContractVersion() + 1, personal.getMine(activityId).getContractVersion());
    }

    @Test void lastPlaceCannotBeOversold() throws Exception {
        var pool = Executors.newFixedThreadPool(2); var start = new CountDownLatch(1);
        try {
            List<Future<Boolean>> results = new ArrayList<>();
            for (long userId : new long[]{user1,user2}) results.add(pool.submit(() -> {
                UserContext.setUserId(userId);
                try { start.await(); submit(); return true; }
                catch (ContractProblemException e) { assertEquals("/problems/activity-full", e.getType()); return false; }
                finally { UserContext.clear(); }
            }));
            start.countDown();
            int successes = 0; for (var r : results) if (r.get(10, TimeUnit.SECONDS)) successes++;
            assertEquals(1, successes);
            assertEquals(1, forms.getForm(activityId).submittedCount());
        } finally { pool.shutdownNow(); }
    }
    @Test void firstSubmissionSerializesWithSchemaEditAndFreezesEvenAfterCancel() throws Exception {
        var pool = Executors.newFixedThreadPool(2); var locked = new CountDownLatch(1); var release = new CountDownLatch(1);
        try {
            Future<?> first = pool.submit(() -> {
                UserContext.setUserId(user1);
                try { new TransactionTemplate(transactions).execute(s -> {
                    activityMapper.lockRegistrationActivity(activityId); locked.countDown();
                    try { assertTrue(release.await(5, TimeUnit.SECONDS)); } catch (InterruptedException e) { throw new IllegalStateException(e); }
                    submit(); return null;
                }); } finally { UserContext.clear(); }
            });
            assertTrue(locked.await(5, TimeUnit.SECONDS));
            Future<?> edit = pool.submit(() -> new TransactionTemplate(transactions).execute(s -> {
                var a = activityMapper.selectForUpdate(activityId);
                forms.validateFormChange(activityId, a.getFormSchema(), schema.replace("学号", "改名"), 1, 2, 2, 1); return null;
            }));
            assertThrows(TimeoutException.class, () -> edit.get(150, TimeUnit.MILLISECONDS));
            release.countDown(); first.get(5, TimeUnit.SECONDS);
            assertInstanceOf(ContractProblemException.class, assertThrows(ExecutionException.class, () -> edit.get(5, TimeUnit.SECONDS)).getCause());
            service.cancelMineContract(activityId, version(personal.getMine(activityId)));
            assertTrue(forms.getForm(activityId).frozen());
            assertThrows(ContractProblemException.class, () -> new TransactionTemplate(transactions).execute(s -> {
                var a = activityMapper.selectForUpdate(activityId);
                forms.validateFormChange(activityId, a.getFormSchema(), schema.replace("学号", "改名"), 1, 2, 2, 1); return null;
            }));
        } finally { release.countDown(); pool.shutdownNow(); }
    }
    @Test void unknownMainUsesDeadlineForCancellationAndHiddenHistorySurvives() throws Exception {
        var first = submit();
        registrationEnd = java.time.LocalDateTime.now(TimeConfig.BUSINESS_ZONE).minusSeconds(1);
        problem(post(route).contentType("application/json").content(request(answers)), 409, "registration-already-exists");
        assertEquals(first.getId(), personal.getMine(activityId).getId());
        assertEquals("/problems/registration-cancellation-closed", assertThrows(ContractProblemException.class,
                () -> service.cancelMineContract(activityId, version(first))).getType());
        registrationEnd = java.time.LocalDateTime.now(TimeConfig.BUSINESS_ZONE).plusHours(1);
        var cancelled = service.cancelMineContract(activityId, version(first));
        registrationEnd = java.time.LocalDateTime.now(TimeConfig.BUSINESS_ZONE).minusSeconds(1);
        problem(post(route).header("If-Match", tag(cancelled)).contentType("application/json").content(request(answers)),
                409, "registration-not-open");
        jdbc.update("UPDATE activity SET deleted_at=NOW() WHERE id=?", activityId);
        mvc.perform(get(route + "/me")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.answers[0].value").value("001"));
        assertThrows(ContractProblemException.class, () -> forms.getForm(activityId));
    }

    @Test void draftDownEndedCancelledDeletedAndBeforeStartRejectNewSubmissions() throws Exception {
        for (String state : List.of("publish_status=0", "publish_status=2", "publish_status=1,lifecycle_status=2",
                "lifecycle_status=1", "lifecycle_status=0,deleted_at=NOW()")) {
            jdbc.update("UPDATE activity SET " + state + " WHERE id=?", activityId);
            problem(post(route).contentType("application/json").content(request(answers)), 409, "registration-not-open");
        }
        jdbc.update("UPDATE activity SET deleted_at=NULL WHERE id=?", activityId);
        registrationStart = java.time.LocalDateTime.now(TimeConfig.BUSINESS_ZONE).plusHours(1);
        problem(post(route).contentType("application/json").content(request(answers)), 409, "registration-not-open");
        assertNull(personal.getMine(activityId));
    }

    @Test void qualificationAndVisibilityAreRecheckedBeforeCommittingAnOccupiedPlace() throws Exception {
        jdbc.update("UPDATE activity SET registration_audience=JSON_OBJECT('organizationIds',JSON_ARRAY('org-a')) WHERE id=?",
                activityId);
        var body = request(answers);
        problem(post(route).contentType("application/json").content(body), 403, "activity-registration-ineligible");
        when(people.trustedBoundPerson(user1)).thenReturn("person-a");
        var now = java.time.LocalDateTime.now(TimeConfig.BUSINESS_ZONE);
        when(people.now()).thenReturn(now);
        // The organization cannot be verified: neither silently permit nor report a definite denial.
        problem(post(route).contentType("application/json").content(body), 503, "service-unavailable");
        when(people.positiveOrganizations("person-a", now)).thenReturn(List.of("org-a"));
        when(people.trustedBoundPerson(user1)).thenReturn("person-a", (String) null);
        problem(post(route).contentType("application/json").content(body), 403, "activity-registration-ineligible");
        assertNull(personal.getMine(activityId));
        assertFalse(forms.getForm(activityId).frozen());

        when(people.trustedBoundPerson(user1)).thenReturn("person-a");
        doNothing().doThrow(ContractProblemException.notFound("不可见"))
                .when(visibility).requireVisible(activityId, user1);
        problem(post(route).contentType("application/json").content(body), 404, "not-found");
        assertNull(personal.getMine(activityId));
        // A second request also sees the lost access on entry.
        problem(post(route).contentType("application/json").content(body), 404, "not-found");
        doNothing().when(visibility).requireVisible(activityId, user1);
        assertEquals(0, forms.getForm(activityId).submittedCount());
        var first = submit();
        assertEquals(1, forms.getForm(activityId).submittedCount());
        var cancelled = service.cancelMineContract(activityId, version(first));
        when(people.trustedBoundPerson(user1)).thenReturn(null);
        problem(post(route).header("If-Match", tag(cancelled)).contentType("application/json").content(body),
                403, "activity-registration-ineligible");
        assertEquals(cancelled.getContractVersion(), personal.getMine(activityId).getContractVersion());
        assertEquals(0, forms.getForm(activityId).submittedCount());
    }

    @Test void selfSelectionAndFailureToAssignRollBackTheRegistration() throws Exception {
        when(participationMapper.management(activityId)).thenReturn(new ActivityParticipationMapper.Management(
                activityId, "org-a", "PUBLIC", "{}", "{\"allocation\":\"SELF_SELECT\"}", "[]", "item-a"));
        when(participationMapper.bindings(activityId)).thenReturn(List.of(
                new ActivityParticipationMapper.Binding("A", "session-a", 1),
                new ActivityParticipationMapper.Binding("B", "session-b", 1)));
        String body = request(answers);
        String selected = body.substring(0, body.length() - 1) + ",\"sessionId\":\"session-b\"}";
        problem(post(route).contentType("application/json").content(selected), 403, "forbidden");
        when(people.trustedBoundPerson(user1)).thenReturn("person-a");
        problem(post(route).contentType("application/json").content(body), 400, "validation-error");
        problem(post(route).contentType("application/json").content(selected.replace("session-b", "unknown")),
                400, "validation-error");
        assertNull(personal.getMine(activityId));
        verifyNoInteractions(hours);

        doThrow(ContractProblemException.conflict("service-state-conflict", "场次已满")).doNothing()
                .when(hours).assign(eq("item-a"), eq("session-b"), eq("person-a"), anyLong(), eq(user1));
        problem(post(route).contentType("application/json").content(selected), 409, "service-state-conflict");
        assertFalse(forms.getForm(activityId).frozen());
        assertEquals(0, forms.getForm(activityId).submittedCount());
        when(hours.assigned(anyLong())).thenReturn("session-b");
        mvc.perform(post(route).contentType("application/json").content(selected)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.sessionId").value("session-b"));
        var first = personal.getMine(activityId);
        verify(hours).assign("item-a", "session-b", "person-a", first.getId(), user1);
        problem(put(route + "/me").header("If-Match", tag(first)).contentType("application/json")
                .content(selected.replace("session-b", "session-a")), 409, "registration-state-conflict");
        doThrow(ContractProblemException.conflict("service-state-conflict", "释放失败")).doNothing()
                .when(hours).release(first.getId());
        problem(post(route + "/me:cancel").header("If-Match", tag(first)), 409, "service-state-conflict");
        assertEquals(first.getContractVersion(), personal.getMine(activityId).getContractVersion());
        assertEquals(1, forms.getForm(activityId).submittedCount());
        mvc.perform(post(route + "/me:cancel").header("If-Match", tag(first))).andExpect(status().isOk())
                .andExpect(jsonPath("$.sessionId").doesNotExist());
        verify(hours, times(2)).release(first.getId());
        assertEquals(0, forms.getForm(activityId).submittedCount());
    }

    @Test void userCannotReadOtherAnswersOrManage() throws Exception {
        var first = submit();
        long id = first.getId();
        UserContext.setUserId(user2);
        assertNull(personal.getMine(activityId));
        problem(get(route + "/me"), 404, "not-found");
        problem(post(route + "/me:cancel").header("If-Match", tag(first)), 404, "not-found");
        allowAdmin = false;
        assertEquals(403, assertThrows(ContractProblemException.class,
                () -> reports.pageAdminContract(activityId, null, 1, 20)).getStatus().value());
        assertEquals(403, assertThrows(ContractProblemException.class,
                () -> reports.pageCandidates(9L, null, 1, 20)).getStatus().value());
        assertEquals(403, assertThrows(ContractProblemException.class, () -> reports.exportXlsx(activityId, null)).getStatus().value());
        assertEquals(403, assertThrows(ContractProblemException.class,
                () -> service.invalidateContract(activityId, id, "test", version(first))).getStatus().value());
        assertEquals(1, mapper.selectById(id).getStatus());
    }

    @Test void listExportStatusAndActivityOwnershipMatch() throws Exception {
        var first = submit();
        assertThrows(ContractProblemException.class, () -> reports.pageAdminContract(activityId + 999999, 1, 1, 20));
        var page = reports.pageAdminContract(activityId, 1, 1, 20);
        assertEquals(1, page.items().size());
        assertEquals(1, page.totalItems());
        assertEquals(first.getId(), page.items().get(0).getId());
        // The authorized formal list includes answers; the old internal cursor summary did not.
        assertEquals(parse(data), page.items().get(0).getFormData());
        assertEquals(Map.of(activityId, 1L), forms.countSubmittedByActivityIds(List.of(activityId)));
        String adminList = "/v1/admin/activities/" + activityId + "/registrations";
        mvc.perform(get(adminList).param("status", "SUBMITTED").param("pageSize", "1"))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].registrationId").value(first.getId().toString()))
                .andExpect(jsonPath("$.items[0].registrationEtag").value(tag(first)))
                .andExpect(jsonPath("$.items[0].answers[0].value").value("001"))
                .andExpect(jsonPath("$.items[0].formData").doesNotExist())
                .andExpect(jsonPath("$.nextCursor").doesNotExist());
        assertTrue(reports.pageAdminContract(activityId, 1, 2, 20).items().isEmpty());
        service.cancelMineContract(activityId, version(first));
        assertTrue(reports.pageAdminContract(activityId, 1, 1, 20).items().isEmpty());
        assertEquals(1, reports.pageAdminContract(activityId, 2, 1, 20).totalItems());
        assertTrue(forms.countSubmittedByActivityIds(List.of(activityId)).isEmpty());
        try (var book = new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(reports.exportXlsx(activityId, 2)))) {
            assertEquals(2, book.getSheetAt(0).getPhysicalNumberOfRows());
            assertEquals("001", book.getSheetAt(0).getRow(1).getCell(3).getStringCellValue());
        }
    }
    @Test void limitsAndDatabaseUniqueConstraintAreEnforced() {
        submit();
        jdbc.update("UPDATE activity SET capacity=2 WHERE id=?", activityId);
        UserContext.setUserId(user2); submit();
        assertThrows(ContractProblemException.class, () -> new TransactionTemplate(transactions).execute(s -> {
            var a = activityMapper.selectForUpdate(activityId);
            forms.validateFormChange(activityId, a.getFormSchema(), a.getFormSchema(), 1, 2, 2, 1); return null;
        }));
        assertThrows(org.springframework.dao.DuplicateKeyException.class, () -> jdbc.update("INSERT INTO activity_registration(activity_id,user_id,form_data,status,submitted_at) VALUES(?,?,?,1,NOW())", activityId, user1, data));
    }
    @Test void rollbackDoesNotConsumeSlotOrFreezeForm() {
        new TransactionTemplate(transactions).execute(s -> { submit(); s.setRollbackOnly(); return null; });
        assertEquals(0, forms.getForm(activityId).submittedCount());
        assertFalse(forms.getForm(activityId).frozen());
        assertNotNull(submit());
    }
    @Test void submissionAndCancellationNeedNoFeatureSwitch() throws Exception {
        var accepted = submit();
        assertNotNull(accepted);
        assertEquals(accepted.getId(), personal.getMine(activityId).getId());
        problem(post(route).contentType("application/json").content(request(answers)), 409, "registration-already-exists");
        var cancelled = service.cancelMineContract(activityId, version(accepted));
        assertEquals(2, cancelled.getStatus());
        assertEquals(accepted.getId(), service.submitContract(activityId, formVersion, parse(answers),
                version(cancelled), null).registration().getId());
    }

    ActivityTestServices activityOwner() {
        var content = mock(cn.jualn.miniapp.module.eventcontent.service.EventContentService.class);
        var savedActions = new java.util.concurrent.atomic.AtomicReference<List<cn.jualn.miniapp.module.eventcontent.model.EventParticipationAction>>(List.of());
        doNothing().when(content).saveSections(any(), anyLong(), any());
        doAnswer(invocation -> { savedActions.set(invocation.getArgument(2)); return null; })
                .when(content).saveActions(any(), anyLong(), any());
        when(content.actions(any(), anyLong())).thenAnswer(ignored -> savedActions.get());
        var timeline = mock(cn.jualn.miniapp.module.timeline.service.TimelineService.class);
        var savedTimeline = new java.util.concurrent.atomic.AtomicReference<List<cn.jualn.miniapp.module.timeline.model.TimelineFact>>(List.of());
        doAnswer(invocation -> {
            cn.jualn.miniapp.module.timeline.service.ReplaceTimelineCommand value = invocation.getArgument(0);
            savedTimeline.set(value.getTimelines().stream().map(item -> cn.jualn.miniapp.module.timeline.model.TimelineFact.builder()
                    .nodeKey(item.getNodeKey()).nodeType(item.getNodeType()).label(item.getLabel())
                    .description(item.getDescription()).location(item.getLocation())
                    .startTime(item.getStartTime()).endTime(item.getEndTime())
                    .startPrecision(item.getStartPrecision()).endPrecision(item.getEndPrecision())
                    .timeDescription(item.getTimeDescription()).sortOrder(item.getSortOrder()).build()).toList());
            return null;
        }).when(timeline).replaceTimelines(any());
        when(timeline.listTimelinesByTarget(any(), anyLong())).thenAnswer(ignored -> savedTimeline.get());
        var owner = new ActivityTestServices(org.mockito.Mockito.mock(cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization.class), content, activityMapper,
                mock(cn.jualn.miniapp.module.activity.service.query.ActivityReadModelMapper.class), mock(ActivityEnrollmentService.class),
                mock(cn.jualn.miniapp.module.media.TestMediaService.class),
                mock(cn.jualn.miniapp.module.media.TestMediaService.class), mock(cn.jualn.miniapp.module.user.service.profile.PublicProfiles.class),
                timeline, mock(cn.jualn.miniapp.infrastructure.cache.RedisService.class),
                mock(cn.jualn.miniapp.module.interact.service.like.InteractionLikeQueries.class), mock(cn.jualn.miniapp.module.notify.api.NotifyService.class),
                new cn.jualn.miniapp.module.eventcontent.service.EventContactCodec(new com.fasterxml.jackson.databind.ObjectMapper()),
                new ActivityParticipationPolicy(),
                forms);
        return owner.transactions(transactions);
    }
    cn.jualn.miniapp.module.activity.model.management.ActivityDraftCommand command() {
        return cn.jualn.miniapp.module.activity.model.management.ActivityDraftCommand.builder()
                .operatorId(user1).title("个人表单测试")
                .summary("表单介绍").audienceSummary("全院学生").organizer("运维")
                .category(cn.jualn.miniapp.module.activity.model.ActivityCategory.OTHER).audienceDepartmentIds("[]")
                .registrationMode(2).participantMode(1).formSchema(parse(schema)).capacity(2).capacityUnit(1)
                .contactsJson("[]")
                .sections(List.of(cn.jualn.miniapp.module.eventcontent.model.EventContentSection.builder()
                        .sectionKey("intro").title("介绍").content("表单介绍").contentFormat(0).sortOrder(0).build()))
                .actions(List.of())
                .timelineItems(List.of(cn.jualn.miniapp.module.timeline.model.TimelineNodeDraft.builder()
                        .nodeKey("registration-end").nodeType("REGISTRATION_END").label("报名截止")
                        .startTime(java.time.LocalDateTime.now(TimeConfig.BUSINESS_ZONE).plusDays(1)).startPrecision(2)
                        .endPrecision(0).sortOrder(0).build()))
                .attachmentLinks(List.of()).build();
    }
    @Test void adminSavePublishAndEditUseSameFreezeAndLimitRules() {
        ActivityTestServices owner = activityOwner();
        var command = command();
        long id = owner.drafts().createAdminActivity(command); command.setId(id);
        assertEquals(parse(schema), parse(activityMapper.selectForUpdate(id).getFormSchema()));
        assertNull(activityMapper.selectForUpdate(id).getFormVersion());
        owner.lifecycle().publishAdminActivity(id, user1);
        assertEquals("activity-" + id + "-form-v1", activityMapper.selectForUpdate(id).getFormVersion());
        service.submitContract(id, activityMapper.selectRegistrationActivity(id).getFormVersion(), parse(answers), null, null);
        command.setFormSchema(null); command.setCapacity(null); command.setCapacityUnit(null); command.setLocation("新地点");
        owner.drafts().updateAdminActivity(command);
        assertNull(activityMapper.selectForUpdate(id).getCapacity());
        assertEquals("新地点", activityMapper.selectForUpdate(id).getLocation());
        assertEquals(parse(schema), parse(activityMapper.selectForUpdate(id).getFormSchema()));
        command.setFormSchema(parse(schema.replace("学号", "修改标题")));
        assertThrows(ContractProblemException.class, () -> owner.drafts().updateAdminActivity(command));
        command.setFormSchema(null); command.setRegistrationMode(3);
        assertThrows(ContractProblemException.class, () -> owner.drafts().updateAdminActivity(command));
        command.setRegistrationMode(2); command.setCapacity(null); command.setCapacityUnit(null);
        owner.drafts().updateAdminActivity(command);
        assertNull(activityMapper.selectForUpdate(id).getCapacity());
        assertEquals("activity-" + id + "-form-v1", activityMapper.selectForUpdate(id).getFormVersion());
    }
    @Test void twentyConcurrentDuplicateSubmissionsKeepOneBusinessFact() throws Exception {
        var pool = Executors.newFixedThreadPool(20); var start = new CountDownLatch(1);
        try {
            List<Future<Boolean>> results = new ArrayList<>();
            for (int index = 0; index < 20; index++) results.add(pool.submit(() -> {
                UserContext.setUserId(user1);
                try {
                    start.await();
                    return service.submitContract(activityId, formVersion, parse(answers), null, null).created();
                } catch (ContractProblemException conflict) {
                    assertEquals(409, conflict.getStatus().value());
                    assertEquals("/problems/registration-already-exists", conflict.getType());
                    return false;
                } finally { UserContext.clear(); }
            }));
            start.countDown();
            int created = 0;
            for (var result : results) if (result.get(15, TimeUnit.SECONDS)) created++;
            assertEquals(1, created);
            var accepted = personal.getMine(activityId);
            assertEquals(1L, accepted.getContractVersion());
            assertEquals(parse(data), accepted.getFormData());
            assertEquals(1, jdbc.queryForObject(
                    "SELECT COUNT(*) FROM activity_registration WHERE activity_id=? AND user_id=?",
                    Integer.class, activityId, user1));
            assertEquals(1, forms.getForm(activityId).submittedCount());
        } finally { pool.shutdownNow(); }
    }
    @Test void hundredUsersCompetingForTenPlacesNeverOversell() throws Exception {
        jdbc.update("UPDATE activity SET capacity=10 WHERE id=?", activityId);
        List<Long> users = new ArrayList<>();
        for (int index = 0; index < 100; index++) users.add(newUser());
        var pool = Executors.newFixedThreadPool(20); var start = new CountDownLatch(1);
        try {
            List<Future<Boolean>> results = new ArrayList<>();
            for (long userId : users) results.add(pool.submit(() -> {
                UserContext.setUserId(userId);
                try { start.await(); submit(); return true; }
                catch (ContractProblemException full) { assertEquals("/problems/activity-full", full.getType()); return false; }
                finally { UserContext.clear(); }
            }));
            start.countDown();
            int successes = 0;
            for (Future<Boolean> result : results) if (result.get(20, TimeUnit.SECONDS)) successes++;
            assertEquals(10, successes);
            assertEquals(10, jdbc.queryForObject(
                    "SELECT COUNT(*) FROM activity_registration WHERE activity_id=? AND status=1",
                    Integer.class, activityId));
            assertEquals(10, forms.getForm(activityId).submittedCount());
        } finally { pool.shutdownNow(); }
    }
    @Test void concurrentCancelAndReenrollKeepOneRowAndConsistentCount() throws Exception {
        submit();
        var pool = Executors.newFixedThreadPool(10); var start = new CountDownLatch(1);
        try {
            List<Future<?>> results = new ArrayList<>();
            for (int index = 0; index < 20; index++) {
                boolean cancel = index % 2 == 0;
                results.add(pool.submit(() -> {
                    UserContext.setUserId(user1);
                    try {
                        try { start.await(); }
                        catch (InterruptedException interrupted) {
                            Thread.currentThread().interrupt();
                            throw new IllegalStateException(interrupted);
                        }
                        var observed = personal.getMine(activityId);
                        try {
                            if (cancel) service.cancelMineContract(activityId, version(observed));
                            else service.submitContract(activityId, formVersion, parse(answers), version(observed), null);
                        } catch (ContractProblemException conflict) {
                            if (conflict.getStatus().value() == 412) {
                                assertEquals("/problems/revision-mismatch", conflict.getType());
                            } else {
                                assertFalse(cancel);
                                assertEquals(409, conflict.getStatus().value());
                                assertEquals("/problems/registration-already-exists", conflict.getType());
                            }
                        }
                    } finally { UserContext.clear(); }
                }));
            }
            start.countDown();
            for (Future<?> result : results) result.get(15, TimeUnit.SECONDS);
            assertEquals(1, jdbc.queryForObject(
                    "SELECT COUNT(*) FROM activity_registration WHERE activity_id=? AND user_id=?",
                    Integer.class, activityId, user1));
            int active = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM activity_registration WHERE activity_id=? AND user_id=? AND status=1",
                    Integer.class, activityId, user1);
            assertEquals(active, forms.getForm(activityId).submittedCount());
            var current = personal.getMine(activityId);
            assertTrue(current.getContractVersion() >= 2);
            assertEquals(active == 1 ? 1 : 2, current.getStatus());
        } finally { pool.shutdownNow(); }
    }

    @Test void publishedPutCanOpenFirstPlatformFormAndReturnsPersistentVersion() {
        ActivityTestServices owner = activityOwner();
        var command = command();
        command.setRegistrationMode(1); command.setFormSchema(null); command.setTimelineItems(List.of());
        command.setCapacity(null); command.setCapacityUnit(null);
        long id = owner.drafts().createAdminActivity(command); command.setId(id); owner.lifecycle().publishAdminActivity(id, user1);
        assertNull(activityMapper.selectForUpdate(id).getFormVersion());

        command.setCanonicalFullReplacement(true); command.setRegistrationMode(2); command.setFormSchema(parse(schema));
        command.setTimelineItems(List.of(cn.jualn.miniapp.module.timeline.model.TimelineNodeDraft.builder()
                .nodeKey("registration-end").nodeType("REGISTRATION_END").label("报名截止")
                .startTime(java.time.LocalDateTime.now(TimeConfig.BUSINESS_ZONE).plusDays(1)).startPrecision(2).endPrecision(0).sortOrder(0).build()));
        var before = activityMapper.selectForUpdate(id);
        var result = owner.drafts().replaceAdminActivity(command,
                cn.jualn.miniapp.common.web.StrongEtag.of("activity", id, before.getContractVersion()));

        String expected = "activity-" + id + "-form-v1";
        assertEquals(expected, result.getFormVersion());
        assertEquals(expected, activityMapper.selectForUpdate(id).getFormVersion());
        assertEquals(expected, owner.adminQueries().getAdminActivityDetail(id).getFormVersion());
    }

    @Test void failedPublishedPlatformEnableRollsBackCoreFieldsAndVersion() {
        ActivityTestServices owner = activityOwner();
        var command = command();
        command.setRegistrationMode(1); command.setFormSchema(null); command.setTimelineItems(List.of());
        command.setCapacity(null); command.setCapacityUnit(null);
        long id = owner.drafts().createAdminActivity(command); command.setId(id); owner.lifecycle().publishAdminActivity(id, user1);
        var before = activityMapper.selectForUpdate(id);

        command.setCanonicalFullReplacement(true); command.setRegistrationMode(2); command.setFormSchema(parse(schema));
        command.setTimelineItems(List.of());
        assertThrows(ContractProblemException.class, () -> owner.drafts().replaceAdminActivity(command,
                cn.jualn.miniapp.common.web.StrongEtag.of("activity", id, before.getContractVersion())));

        var after = activityMapper.selectForUpdate(id);
        assertEquals(1, after.getRegistrationMode());
        assertNull(after.getFormSchema());
        assertNull(after.getFormVersion());
        assertEquals(before.getContractVersion(), after.getContractVersion());
    }
    @Test void publishedFormCannotLoseDefinitionOrUseTeamDateOnlyWindow() {
        ActivityTestServices owner = activityOwner(); var command = command();
        long id = owner.drafts().createAdminActivity(command); command.setId(id); owner.lifecycle().publishAdminActivity(id, user1);
        command.setFormSchema(com.fasterxml.jackson.databind.node.NullNode.instance);
        assertThrows(ContractProblemException.class, () -> owner.drafts().updateAdminActivity(command));
        assertNotNull(activityMapper.selectForUpdate(id).getFormSchema());
        command.setFormSchema(parse(schema)); command.setParticipantMode(2);
        assertThrows(ContractProblemException.class,
                () -> owner.drafts().updateAdminActivity(command));
        command.setParticipantMode(1); command.setTimelineItems(List.of(
                cn.jualn.miniapp.module.timeline.model.TimelineNodeDraft.builder()
                        .nodeKey("registration-end").nodeType("REGISTRATION_END").label("报名截止")
                        .startTime(java.time.LocalDateTime.now(TimeConfig.BUSINESS_ZONE).plusDays(1).toLocalDate().atStartOfDay())
                        .startPrecision(1).endPrecision(0).sortOrder(0).build()));
        assertThrows(ContractProblemException.class, () -> owner.drafts().updateAdminActivity(command));
    }
    @Test void semanticallySameAnswersConflictWithoutNewPlace() throws Exception {
        var values = """
                [{"fieldKey":"student","value":"001"},{"fieldKey":"track","value":["web","ai"]}]
                """;
        mvc.perform(post(route).contentType("application/json").content(request(values))).andExpect(status().isCreated());
        var first = personal.getMine(activityId);
        var reordered = """
                [{"fieldKey":"track","value":["ai","web"]},{"fieldKey":"student","value":"001"}]
                """;
        problem(post(route).contentType("application/json").content(request(reordered)), 409, "registration-already-exists");
        var retry = personal.getMine(activityId);
        assertEquals(first.getId(), retry.getId());
        assertEquals(first.getContractVersion(), retry.getContractVersion());
        assertEquals(parse("{\"student\":\"001\",\"track\":[\"ai\",\"web\"]}"), retry.getFormData());
        assertEquals(1, forms.getForm(activityId).submittedCount());
    }

    @Test void xlsxExportRejectsExcelRowOverflowAndChecksRecordParent() {
        var first = submit();
        jdbc.update("INSERT INTO activity(user_id,title,summary) VALUES(?,'other','text')", user1);
        long other = jdbc.queryForObject("SELECT MAX(id) FROM activity", Long.class);
        assertEquals(404, assertThrows(ContractProblemException.class, () ->
                service.invalidateContract(other, first.getId(), "wrong parent", version(first))).getStatus().value());
        assertEquals(1, personal.getMine(activityId).getStatus());
        var mockMapper = mock(ActivityRegistrationMapper.class);
        var exporter = new ActivityRegistrationReports(authorization(), activityMapper, mockMapper, forms, personal);
        when(mockMapper.countContract(activityId, null))
                .thenReturn((long) ActivityRegistrationExport.MAX_DATA_ROWS + 1);
        assertThrows(IllegalStateException.class,
                () -> exporter.exportXlsx(activityId, null));
        verify(mockMapper, never()).exportContract(anyLong(), any());
    }

    @SuppressWarnings("unchecked")
    private <T> T transactional(T target) {
        var proxy = new ProxyFactory(target);
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        return (T) proxy.getProxy();
    }

    private void wireRegistrations() {
        var timelineService = mock(cn.jualn.miniapp.module.timeline.service.TimelineService.class);
        when(timelineService.listTimelinesByTarget(
                eq(cn.jualn.miniapp.common.enums.TargetType.ACTIVITY), anyLong())).thenAnswer(ignored -> {
            var nodes = new ArrayList<cn.jualn.miniapp.module.timeline.model.TimelineFact>();
            if (registrationStart != null) nodes.add(cn.jualn.miniapp.module.timeline.model.TimelineFact.builder()
                    .nodeType("REGISTRATION_START").startPrecision(2).startTime(registrationStart).build());
            nodes.add(cn.jualn.miniapp.module.timeline.model.TimelineFact.builder()
                    .nodeType("REGISTRATION_END").startPrecision(2).startTime(registrationEnd).build());
            if (mainStart != null) nodes.add(cn.jualn.miniapp.module.timeline.model.TimelineFact.builder()
                    .nodeType("ACTIVITY_START").startPrecision(2).startTime(mainStart).build());
            return nodes;
        });
        var json = new ObjectMapper();
        var authorization = authorization();
        visibility = ActivityTestServices.publicVisibility();
        participationMapper = mock(ActivityParticipationMapper.class);
        hours = mock(ActivityServiceParticipation.class);
        people = mock(PersonBusinessScopes.class);
        var participation = new ActivityParticipationManagement(participationMapper, hours, authorization, people, json);
        var policy = transactional(new ActivityRegistrationPolicyService(visibility, participation, activityMapper, people, json));
        forms = transactional(new ActivityRegistrationForms(visibility, activityMapper, mapper,
                new ActivityParticipationPolicy(), timelineService));
        personal = transactional(new ActivityRegistrationRecords(activityMapper, mapper, forms, participation,
                mock(ActivityPublicHistory.class)));
        service = transactional(new ActivityRegistrationService(visibility, participation, authorization, activityMapper,
                mapper, forms, personal, mock(ActivityReminderCatchUp.class), policy));
        reports = transactional(new ActivityRegistrationReports(authorization, activityMapper, mapper, forms, personal));
    }

    private cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization authorization() {
        return mock(cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization.class, call -> {
            if (!allowAdmin && call.getMethod().getName().startsWith("require"))
                throw ContractProblemException.forbidden("无权限访问");
            return org.mockito.Answers.RETURNS_DEFAULTS.answer(call);
        });
    }
}
