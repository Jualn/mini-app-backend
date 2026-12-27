package cn.jualn.miniapp.module.points.service.hours;

import cn.jualn.miniapp.module.admin.auth.service.AdminRequestAccess;
import cn.jualn.miniapp.module.person.api.AccountBinding;
import cn.jualn.miniapp.module.person.api.DeliveryBinding;
import cn.jualn.miniapp.module.person.api.HistoricalMemberOption;
import cn.jualn.miniapp.module.person.api.OrganizationFact;
import cn.jualn.miniapp.module.person.api.RegisteredMember;
import cn.jualn.miniapp.module.points.service.access.ServiceHoursAuthorization;
import cn.jualn.miniapp.module.points.service.competition.CompetitionClaims;
import cn.jualn.miniapp.module.points.service.entry.PointsQueryService;
import cn.jualn.miniapp.module.points.service.entry.PointsScoring;
import cn.jualn.miniapp.module.points.service.material.PointsMaterialIntake;
import cn.jualn.miniapp.module.points.web.query.PointsEntryResponse;
import cn.jualn.miniapp.module.points.web.query.PointsSummaryResponse;
import cn.jualn.miniapp.module.points.service.entry.PointsEntryClassification;
import cn.jualn.miniapp.module.points.service.imports.ServiceHoursImports;
import cn.jualn.miniapp.module.points.service.learning.PointsLearningCredits;
import cn.jualn.miniapp.module.points.api.LearningCreditAccounting.CreditUpdate;
import cn.jualn.miniapp.module.points.service.notification.ServiceProposalNotifications;
import cn.jualn.miniapp.module.points.service.plan.PointsPlanService;
import cn.jualn.miniapp.module.points.service.report.PointsReports;
import cn.jualn.miniapp.module.points.model.PointsPage.PageResult;

import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import cn.jualn.miniapp.module.points.service.plan.PointsEligibilityFacts;
import cn.jualn.miniapp.common.context.UserContext;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.activity.service.participation.ActivityServiceAttendanceAccess;
import cn.jualn.miniapp.module.authorization.model.RbacModels;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.authorization.service.access.TransactionalAuthorization;
import cn.jualn.miniapp.module.media.service.points.PointMaterialService;
import cn.jualn.miniapp.module.person.service.access.PersonAuthorityGate;
import cn.jualn.miniapp.module.person.mapper.PersonBusinessMapper;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.person.service.access.ServiceImportPersonFacts;
import cn.jualn.miniapp.module.person.service.facts.PersonCatalog;
import cn.jualn.miniapp.module.points.service.acceptance.PointsAcceptancePolicy;
import cn.jualn.miniapp.module.points.web.query.PointsQueryController;
import cn.jualn.miniapp.module.points.web.hours.ServiceHoursController;
import cn.jualn.miniapp.module.points.web.hours.ServiceProposalController;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.util.List;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

import static cn.jualn.miniapp.module.points.model.PointsCalendar.shanghaiDate;
import static cn.jualn.miniapp.module.points.model.PointsCalendar.start;
import static cn.jualn.miniapp.module.points.model.PointsCalendar.wireTime;
import static cn.jualn.miniapp.module.points.model.PointsIdentifiers.id;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@EnabledIfSystemProperty(named = "service.hours.jdbcUrl", matches = "jdbc:mysql://127[.]0[.]0[.]1:[0-9]+/service_hours_test[0-9]+")
class ServiceHoursDatabaseTest {
    private static final ObjectMapper JSON = new cn.jualn.miniapp.config.JacksonConfig()
            .objectMapper(org.springframework.http.converter.json.Jackson2ObjectMapperBuilder.json());
    private static final String ORG = "org-service";
    private static final String PERSON = "person-service";
    private static final long ADMIN = 90L;
    private static final long USER = 91L;
    private static final long DENIED_ADMIN = 99L;
    private static DriverManagerDataSource data;
    private JdbcTemplate db;
    private ServiceHoursMapper store;
    private final QueryCounter queries = new QueryCounter();

    @org.apache.ibatis.plugin.Intercepts(@org.apache.ibatis.plugin.Signature(
            type = org.apache.ibatis.executor.statement.StatementHandler.class, method = "query",
            args = {java.sql.Statement.class, org.apache.ibatis.session.ResultHandler.class}))
    static final class QueryCounter implements org.apache.ibatis.plugin.Interceptor {
        int count;
        int rosterReads;

        @Override
        public Object intercept(org.apache.ibatis.plugin.Invocation invocation) throws Throwable {
            Object result = invocation.proceed();
            count++;
            var sql = ((org.apache.ibatis.executor.statement.StatementHandler) invocation.getTarget())
                    .getBoundSql().getSql().replaceAll("\\s+", " ").trim().toLowerCase(java.util.Locale.ROOT);
            if (sql.contains("activity_session_binding") && sql.contains("count(*) from service_participant")
                    || sql.contains("from service_participant p left join service_record r")
                            && sql.contains("p.person_id = ?")
                    || sql.startsWith("select person_id from service_participant where session_id")) rosterReads++;
            return result;
        }
    }

    @Test
    void pageQueryCounts() throws Exception {
        var mvc = org.springframework.test.web.servlet.setup.MockMvcBuilders
                .standaloneSetup(new ServiceHoursController(core, schedule, recordQueries))
                .setMessageConverters(new org.springframework.http.converter.json.MappingJackson2HttpMessageConverter(JSON))
                .build();
        var date = java.time.LocalDate.of(2099, 1, 1);
        try {
            for (int i = 0; i <= 100; i++) {
                String id = "page-test-" + (1000 + i);
                store.insertItem(new ServiceHoursMapper.Item(id, ORG, i % 2 == 0 ? "VOLUNTEERING" : "SOCIAL_PRACTICE",
                        id, null, "ACTIVE", date.atStartOfDay()), ADMIN);
                if (i % 2 != 0) store.setCredit(id, JSON.createObjectNode().put("enabled", false).toString());
                store.insertSession(new ServiceHoursMapper.Session(id, id, id, date, date, null,
                        "FIXED", 20, null, null, "ACTIVE"), ADMIN);
                store.insertParticipant(new ServiceHoursMapper.Participant(id, PERSON, id, "PERSON_SELECTION",
                        null, "ASSIGNED", null, null, 1, null), ADMIN);
            }
            for (boolean admin : List.of(true, false)) {
                String path = admin ? "/v1/admin/service-items" : "/v1/users/me/service-assignments";
                UserContext.setUserId(admin ? ADMIN : USER);
                for (int limit : List.of(1, 20, 100)) {
                    var request = get(path).param("limit", Integer.toString(limit));
                    if (admin) request.with(adminRequest());
                    queries.count = 0;
                    var response = mvc.perform(request).andExpect(status().isOk()).andReturn().getResponse();
                    var page = body(response.getContentAsString());
                    assertEquals(limit, page.required("items").size());
                    assertTrue(page.required("nextCursor").isTextual());
                    for (int i = 0; i < limit; i++) {
                        var row = page.path("items").get(i);
                        var expected = "page-test-" + (1100 - i);
                        assertEquals(expected, row.at(admin ? "/itemId" : "/item/itemId").asText());
                        if (admin) assertFalse(row.required("credit").required("enabled").asBoolean());
                        else assertEquals(expected, row.at("/session/sessionId").asText());
                    }
                    System.out.println(path + " " + limit + " SQL=" + queries.count);
                    assertEquals(2, queries.count, path);
                }
            }
        } finally {
            db.update("DELETE FROM service_participant WHERE session_id LIKE 'page-test-%'");
            db.update("DELETE FROM service_session WHERE id LIKE 'page-test-%'");
            db.update("DELETE FROM service_item WHERE id LIKE 'page-test-%'");
        }
    }
    private cn.jualn.miniapp.module.points.mapper.PointsReportMapper reportMapper;
    private PersonBusinessMapper personBusinessMapper;
    private org.mybatis.spring.SqlSessionTemplate session;
    private PersonBusinessScopes people;
    private ServiceHoursService core;
    private ServiceSchedule schedule;
    private ServiceCreditChanges credits;
    private ServiceRecordQueries recordQueries;
    private PointsReports reports;
    private PointsPlanService plans;
    private CurrentAuthorization current;
    private PointsQueryService points;
    private PointsEntryClassification classification;
    private String planId;
    private String revisionId;
    private CompetitionClaims claims;
    private PointsLearningCredits learning;
    private ServiceHoursImports imports;
    private ServiceHoursProposals proposals;
    private ServiceProposalNotifications notifications;
    private LocalDate day;

    @BeforeAll
    static void migrate() {
        String url = System.getProperty("service.hours.jdbcUrl");
        String schema = url.substring(url.lastIndexOf('/') + 1);
        var admin = new JdbcTemplate(source(url.substring(0, url.lastIndexOf('/')) + "/mysql"));
        assertEquals(System.getProperty("service.hours.serverUuid"),
                admin.queryForObject("SELECT @@server_uuid", String.class));
        assertTrue(admin.queryForObject("SELECT VERSION()", String.class).startsWith("8.4."));
        admin.execute("CREATE DATABASE " + schema + " CHARACTER SET utf8mb4");
        data = source(url);
        Flyway.configure().dataSource(data).target("107").load().migrate();
        var migration = Flyway.configure().dataSource(data).load();
        var before = migration.info();
        assertEquals("107", before.current().getVersion().getVersion());
        var pending = java.util.Arrays.stream(before.pending())
                .map(step -> step.getVersion().getVersion()).toList();
        // V108–125 introduced unified credits; V126–133 added participation and assessment.
        // Require both historical blocks and execute any later migrations resolved by Flyway.
        var required = java.util.stream.IntStream.rangeClosed(108, 133).mapToObj(Integer::toString).toList();
        assertEquals(required, pending.stream().limit(required.size()).toList());
        var upgraded = migration.migrate();
        assertEquals(pending.size(), upgraded.migrationsExecuted);
        assertEquals(pending, upgraded.migrations.stream().map(step -> step.version).toList());
        migration.validate();
        assertEquals(0, migration.info().pending().length);
        assertEquals(0, migration.migrate().migrationsExecuted);
        seedCreditMemberships(new JdbcTemplate(data));
    }

    private static void seedCreditMemberships(JdbcTemplate db) {
        // Scoring reads membership facts through SQL, independently of the mocked request-time scopes.
        db.update("INSERT INTO user_profile(id, openid, status) VALUES (?, 'service-hours-actor', 1)", ADMIN);
        db.update("""
                INSERT INTO person_foundation_event(id, aggregate_type, aggregate_id, aggregate_version, operation,
                    after_json, operator_user_id, recorded_at, reason, verification_reference, source, receipt_id)
                VALUES ('service-member-event', 'PROFILE', ?, 1, 'fixture', JSON_OBJECT(),
                    ?, UTC_TIMESTAMP(6), 'fixture', 'fixture', 'LOCAL_MANUAL', 'service-member-receipt')
                """, PERSON, ADMIN);
        db.update("""
                INSERT INTO person_profile(id, real_name, status, revision, created_at, updated_at, last_change_id)
                VALUES (?, '人员', 'ACTIVE', 1, UTC_TIMESTAMP(), UTC_TIMESTAMP(), 'service-member-event')
                """, PERSON);
        for (String organization : List.of(ORG, "org-discovery-classification")) {
            cn.jualn.miniapp.module.points.PointApplicationFixture.organization(db, ADMIN, organization);
            db.update("""
                    INSERT INTO person_membership(id, person_id, organization_id, valid_from, created_event_id)
                    VALUES (?, ?, ?, UTC_TIMESTAMP(6) - INTERVAL 1 YEAR, 'service-member-event')
                    """, id(), PERSON, organization);
        }
    }

    private static DriverManagerDataSource source(String url) {
        return new DriverManagerDataSource(url + "?sslMode=DISABLED&allowPublicKeyRetrieval=true", "root", "");
    }

    @BeforeEach
    void setup() throws Exception {
        db = new JdbcTemplate(data);
        var factory = new org.mybatis.spring.SqlSessionFactoryBean();
        factory.setDataSource(data);
        var configuration = new org.apache.ibatis.session.Configuration();
        configuration.setMapUnderscoreToCamelCase(true);
        configuration.addInterceptor(queries);
        factory.setConfiguration(configuration);
        factory.setMapperLocations(new org.springframework.core.io.ClassPathResource("mapper/ServiceHoursMapper.xml"),
                new org.springframework.core.io.ClassPathResource("mapper/PointsPlanMapper.xml"),
                new org.springframework.core.io.ClassPathResource("mapper/PointsReportMapper.xml"),
                new org.springframework.core.io.ClassPathResource("mapper/PointsEntryMapper.xml"),
                new org.springframework.core.io.ClassPathResource("mapper/PointsAssessmentMapper.xml"),
                new org.springframework.core.io.ClassPathResource("mapper/PointsLearningMapper.xml"),
                new org.springframework.core.io.ClassPathResource("mapper/CompetitionMapper.xml"),
                new org.springframework.core.io.ClassPathResource("mapper/PersonMapper.xml"),
                new org.springframework.core.io.ClassPathResource("mapper/ManagedPersonMapper.xml"),
                new org.springframework.core.io.ClassPathResource("mapper/PersonBusinessMapper.xml"));
        session = new org.mybatis.spring.SqlSessionTemplate(java.util.Objects.requireNonNull(factory.getObject()));
        store = session.getMapper(ServiceHoursMapper.class);
        reportMapper = session.getMapper(cn.jualn.miniapp.module.points.mapper.PointsReportMapper.class);
        personBusinessMapper = session.getMapper(PersonBusinessMapper.class);
        day = shanghaiDate(store.now()).minusDays(2);
        people = mock(PersonBusinessScopes.class);
        var directory = new PersonBusinessScopes(personBusinessMapper,
                session.getMapper(cn.jualn.miniapp.module.person.mapper.PersonMapper.class),
                session.getMapper(cn.jualn.miniapp.module.person.mapper.ManagedPersonMapper.class), null);
        when(people.organizationFacts(anyList())).thenAnswer(call -> {
            var result = new java.util.HashMap<String, OrganizationFact>();
            for (String id : call.<List<String>>getArgument(0)) result.put(id, people.organizationFact(id));
            return result;
        });
        when(people.personNames(anyList())).thenAnswer(call -> directory.personNames(call.getArgument(0)));
        when(people.now()).thenAnswer(invocation -> store.now());
        when(people.organizationFact(ORG)).thenReturn(new OrganizationFact(ORG, "组织", "ACTIVE"));
        when(people.personName(PERSON)).thenReturn("人员");
        when(people.cycle(eq(PERSON), eq(ORG), any())).thenReturn("membership");
        when(people.sameCycle(eq(PERSON), eq(ORG), eq("membership"), any())).thenReturn(true);
        when(people.historicalMembers(eq(ORG), any(), any())).thenReturn(List.of(PERSON));
        when(people.importMembers(eq(ORG), any(), any())).thenAnswer(call ->
                people.historicalMembers(ORG, call.getArgument(1), call.getArgument(2)).stream()
                        .map(id -> new HistoricalMemberOption(id, people.personName(id), people.registeredClass(id))).toList());
        when(people.registeredRoster(eq(ORG), any())).thenReturn(List.of(new RegisteredMember(PERSON, "membership")));
        when(people.trustedBoundPerson(USER)).thenReturn(PERSON);
        when(people.currentAccountBinding(USER)).thenReturn(new AccountBinding(PERSON, "binding"));
        when(people.deliveryBinding(PERSON)).thenReturn(new DeliveryBinding("ACTIVE", USER, "binding"));
        when(people.developmentStage(eq(PERSON), any())).thenReturn("stage");

        var permissions = java.util.Arrays.stream(ServiceHoursAuthorization.Duty.values()).map(ServiceHoursDatabaseTest::permission).toList();
        var root = new RbacModels.Grant("root", "ROOT", "AUTHORIZATION", "GLOBAL", List.of("authorization:root-manage"), null);
        var decision = new RbacModels.Decision(ADMIN, RbacModels.Source.ASSIGNMENT, "version", "catalog", store.now(),
                true, List.of(root), List.of(new RbacModels.OwnerCapability("root", "POINTS", "GLOBAL", permissions)));
        var excluded = new RbacModels.Decision(DENIED_ADMIN, RbacModels.Source.ASSIGNMENT, "version", "catalog",
                store.now(), true, List.of(new RbacModels.Grant("wrong", "SERVICE_HOURS_RECOGNIZE_V1", "POINTS",
                "GLOBAL", List.of("points:service-hours-recognize"), null, "SERVICE_HOURS_RECOGNIZE",
                new cn.jualn.miniapp.module.authorization.model.UnifiedModels.Target("ORGANIZATION", null, "other"))));
        current = mock(CurrentAuthorization.class);
        when(current.current(ADMIN)).thenReturn(decision);
        when(current.current(DENIED_ADMIN)).thenReturn(excluded);
        var auth = mock(TransactionalAuthorization.class);
        when(auth.currentNow(ADMIN)).thenReturn(decision);
        when(auth.currentNow(DENIED_ADMIN)).thenReturn(excluded);
        var authorization = new ServiceHoursAuthorization(current, auth, people);
        var activityAccess = mock(ActivityServiceAttendanceAccess.class);
        core = proxy(new ServiceHoursService(store, authorization, people, activityAccess, JSON));
        schedule = proxy(new ServiceSchedule(store, authorization, people, activityAccess, JSON));
        credits = proxy(new ServiceCreditChanges(store, authorization, JSON));
        recordQueries = proxy(new ServiceRecordQueries(store, authorization));
        var planMapper = session.getMapper(cn.jualn.miniapp.module.points.mapper.PointsPlanMapper.class);
        var entryMapper = session.getMapper(cn.jualn.miniapp.module.points.mapper.PointsEntryMapper.class);
        plans = proxy(new PointsPlanService(planMapper, entryMapper, store, authorization, people, JSON));
        var learningMapper = session.getMapper(cn.jualn.miniapp.module.points.mapper.PointsLearningMapper.class);
        var competitionMapper = session.getMapper(cn.jualn.miniapp.module.points.mapper.CompetitionMapper.class);
        var scoring = proxy(new PointsScoring(plans, planMapper, entryMapper, learningMapper, competitionMapper, store, JSON));
        points = proxy(new PointsQueryService(plans, planMapper, entryMapper, learningMapper,
                competitionMapper, store, authorization, people, scoring));
        classification = proxy(new PointsEntryClassification(plans, entryMapper, store, authorization, JSON, points));
        learning = proxy(new PointsLearningCredits(plans, planMapper, learningMapper, store, points));
        when(people.positiveOrganizations(eq(PERSON), any())).thenReturn(List.of(ORG));
        planId = truth(plans.create(ADMIN, id(), body("""
                {"organizationId":"org-service","name":"验证计分方案"}
                """)), "planId");
        revisionId = truth(plans.publish(ADMIN, planId, id(), planRevision("""
                {"expectedVersion":"1","effectiveFrom":"%s","historyVisibility":"MEMBERSHIP_PERIOD_ONLY",
                 "rules":[{"project":"VOLUNTEERING","kind":"AGGREGATE_MINUTES","minutesPerPoint":120},
                          {"project":"DUTY_SERVICE","kind":"AGGREGATE_MINUTES","minutesPerPoint":180},
                          {"project":"LEARNING_TASK","kind":"APPROVED_TASK","points":"1.00"},
                          {"project":"SOCIAL_PRACTICE","kind":"PER_OCCURRENCE","basePoints":"1.00",
                           "thresholdMinutes":120,"minutesPerPoint":120,"maxPoints":"2.00"},
                          {"project":"COMPETITION","kind":"BEST_AWARD","participationPoints":"0.50","schoolAwardPoints":"1.00",
                           "provincialAwardPoints":"2.00","nationalAwardPoints":"3.00"}],
                 "classificationRules":[]}
                """.formatted(day.minusYears(10)))), "revisionId");
        var identifiers = mock(ServiceImportPersonFacts.class);
        when(identifiers.personForStudentNumber("00123")).thenReturn(PERSON);
        when(identifiers.protectStudentNumber(anyString(), eq("00123"))).thenReturn(new byte[]{1});
        when(identifiers.readStudentNumber(anyString(), any())).thenReturn("00123");
        imports = proxy(new ServiceHoursImports(store, core, authorization, people, identifiers, JSON));
        var catalog = mock(PersonCatalog.class);
        when(catalog.pointsPolicyReady()).thenReturn(true);
        when(catalog.pointsEligibleStage("stage")).thenReturn(true);
        var acceptance = mock(PointsAcceptancePolicy.class);
        when(acceptance.qualified(ORG)).thenReturn(true);
        notifications = mock(ServiceProposalNotifications.class);
        var material = mock(PointMaterialService.class);
        proposals = proxy(new ServiceHoursProposals(store, core, authorization, people, catalog, acceptance,
                material, notifications, JSON));
        claims = proxy(new CompetitionClaims(session.getMapper(cn.jualn.miniapp.module.points.mapper.CompetitionMapper.class),
                planMapper, plans, store, authorization, people, proposals, acceptance, material, notifications, JSON));
        reports = proxy(new PointsReports(store, reportMapper, authorization, people, JSON, plans, scoring, claims));
    }

    @AfterEach
    void clearUser() { UserContext.clear(); }

    @Test
    void templatePagesSkipFilteredRowsAcrossDatabaseWindows() {
        String org = "template-window-org";
        db.update("""
                INSERT INTO points_report_template (id, organization_id, plan_id, version, definition)
                WITH RECURSIVE sequence_numbers(n) AS (
                    SELECT 1 UNION ALL SELECT n + 1 FROM sequence_numbers WHERE n < 103
                )
                SELECT CONCAT('template-', LPAD(n, 3, '0')), ?, ?, 1,
                       JSON_OBJECT('recordBasis', 'ORIGIN_ORGANIZATION', 'name', IF(n > 100, 'match', 'skip'))
                FROM sequence_numbers
                """, org, planId);
        var first = reports.templates(ADMIN, org, "match", 2, null);
        assertEquals(List.of("template-101", "template-102"),
                first.items().stream().map(PointsReports.ReportTemplate::templateId).toList());
        assertNotNull(first.nextCursor());
        var last = reports.templates(ADMIN, org, "match", 2, first.nextCursor());
        assertEquals(List.of("template-103"), last.items().stream().map(PointsReports.ReportTemplate::templateId).toList());
        assertNull(last.nextCursor());
        assertThrows(ContractProblemException.class, () -> reports.templates(ADMIN, org, "skip", 2, first.nextCursor()));
    }

    @Test
    void eligibilityDistinguishesDatesAndOrganizationsAcrossWindows() {
        var facts = new PointsEligibilityFacts(store);
        var keys = java.util.stream.IntStream.range(0, 101)
                .mapToObj(i -> PointsEligibilityFacts.key(PERSON, ORG, day.minusDays(i), day.minusDays(i), null))
                .toList();
        facts.load(keys);
        for (var key : keys) {
            var evidence = facts.get(key);
            assertTrue(evidence.member());
            assertNull(evidence.participantId());
        }
        assertEquals(store.profile(PERSON, ORG, day), facts.get(keys.get(0)).profile());
        assertFalse(facts.get(PointsEligibilityFacts.key(PERSON, ORG, day.minusYears(2), day, null)).member());
        assertFalse(facts.get(PointsEligibilityFacts.key(PERSON, "outside", day, day, null)).member());
        assertNull(facts.get(PointsEligibilityFacts.key("missing", ORG, day, day, null)).profile());
    }

    @Test
    void reportInputsKeepPersonKeysAndEmptyScopesCannotExpand() {
        var ids = List.of(PERSON, "missing-person");
        assertEquals(Map.of(PERSON, people.personName(PERSON)), people.personNames(ids));
        var rows = reportMapper.reportProfiles(ids, ORG, day);
        assertEquals(1, rows.size());
        assertEquals(PERSON, rows.get(0).personId());
        assertEquals(store.profile(PERSON, ORG, day), rows.get(0).profile());
        var facts = session.getMapper(cn.jualn.miniapp.module.person.mapper.PersonMapper.class);
        db.update("""
                INSERT INTO person_organization(id,name,description,status,revision,created_at,updated_at,last_change_id,type)
                VALUES ('growth-branch','branch','fixture','ACTIVE',1,UTC_TIMESTAMP(),UTC_TIMESTAMP(),'service-member-event','PARTY_BRANCH')
                """);
        db.update("""
                INSERT INTO person_membership(id,person_id,organization_id,valid_from,created_event_id)
                VALUES ('growth-cycle',?,'growth-branch',UTC_TIMESTAMP(),'service-member-event')
                """, PERSON);
        assertEquals(java.util.Set.of("growth-branch"), facts.activeBranches(List.of("growth-branch", "missing")));
        assertTrue(personBusinessMapper.candidateLocalFacts(ids, List.of("growth-branch", "other")).isEmpty());
        assertTrue(personBusinessMapper.personBindings(ids).isEmpty());
        assertTrue(personBusinessMapper.admissionYears(ids).isEmpty());
        var branch = facts.branchMemberships(PERSON, "growth-branch");
        assertEquals(1, branch.size());
        assertEquals("growth-cycle", branch.get(0).membershipId());
        assertTrue(personBusinessMapper.candidateMemberships(ids).stream()
                .anyMatch(row -> "growth-cycle".equals(row.getId()) && PERSON.equals(row.getPersonId())));
        assertNull(branch.get(0).localCycle());
        var states = facts.organizationRows(List.of(ORG, "missing-organization"));
        assertEquals(1, states.size());
        assertEquals(ORG, states.get(0).organizationId());
        assertEquals("ACTIVE", states.get(0).status());
        var plans = session.getMapper(cn.jualn.miniapp.module.points.mapper.PointsPlanMapper.class);
        assertTrue(plans.plans(java.util.Set.of(), 0, 10).isEmpty());
        var competitions = session.getMapper(cn.jualn.miniapp.module.points.mapper.CompetitionMapper.class);
        assertTrue(competitions.claims(java.util.Set.of(), null, 0, 10).isEmpty());
    }

    @Test
    void boundedRosterQueriesAndCapacityRollback() throws Exception {
        when(people.cycle(anyString(), eq(ORG), any())).thenReturn("membership");
        when(people.personName(anyString())).thenAnswer(call -> call.getArgument(0));
        for (int size : List.of(1, 20, 100)) {
            String item = item("VOLUNTEERING", "batch-item-" + size);
            String sessionId = truth(schedule.createSession(ADMIN, item, "batch-session-" + size, body("""
                    {"title":"批量场次","date":"%s","attendanceRule":{"mode":"FIXED","minutes":20}}
                    """.formatted(day))), "sessionId");
            var ids = java.util.stream.IntStream.range(0, size).mapToObj(i -> "batch-person-" + size + "-" + i).toList();
            queries.count = 0;
            for (var person : ids) {
                assertFalse(store.full(sessionId));
                assertNull(store.participant(sessionId, person));
            }
            int oldReads = queries.count;
            var request = JSON.createObjectNode().put("source", "PERSON_SELECTION");
            var peopleIds = request.putArray("personIds");
            ids.forEach(peopleIds::add);
            queries.rosterReads = 0;
            assertEquals(size, core.addParticipants(ADMIN, sessionId, "batch-roster-" + size, request).path("items").size());
            int newReads = queries.rosterReads;
            assertEquals(2 * size, oldReads);
            assertEquals(2, newReads);
            System.out.printf("service add-participants %d: capacity/duplicate SQL=%d -> %d%n", size, oldReads, newReads);
            var duplicate = JSON.createObjectNode().put("source", "PERSON_SELECTION");
            duplicate.putArray("personIds").add("will-roll-back").add(ids.get(0));
            assertThrows(ContractProblemException.class, () -> core.addParticipants(ADMIN, sessionId, "batch-duplicate-" + size, duplicate));
            assertNull(store.participant(sessionId, "will-roll-back"));
        }

        // Synthetic linked activity with an actual two-place capacity. The fixture uses an
        // explicit Activity access double; this tests SQL and transactional rollback, not concurrent locking.
        long activity = 712212L;
        db.update("INSERT INTO activity(id,user_id,title) VALUES (?,?,'capacity fixture')", activity, ADMIN);
        String item = id(), sessionId = id();
        store.insertItem(new ServiceHoursMapper.Item(item, ORG, "VOLUNTEERING", "Capacity", activity, "ACTIVE", store.now()), ADMIN);
        store.insertSession(new ServiceHoursMapper.Session(sessionId,item,"Capacity",day,day,null,"FIXED",20,null,null,"ACTIVE"), ADMIN);
        db.update("INSERT INTO activity_management(activity_id,organization_id,visibility,management,unit_names,item_id) VALUES (?,?,'PUBLIC',JSON_OBJECT(),JSON_ARRAY(),?)", activity, ORG, item);
        db.update("INSERT INTO activity_session_binding(activity_id,session_key,session_id,capacity) VALUES (?,'capacity',?,2)",activity,sessionId);
        assertEquals(2L, store.remainingCapacity(sessionId));
        var tooMany = body("""
                {"source":"PERSON_SELECTION","personIds":["capacity-1","capacity-2","capacity-3"]}
                """);
        assertThrows(ContractProblemException.class, () -> core.addParticipants(ADMIN, sessionId, "capacity-overflow", tooMany));
        assertEquals(2L, store.remainingCapacity(sessionId));
        assertNull(store.participant(sessionId, "capacity-1"));
        var justEnough = body("""
                {"source":"PERSON_SELECTION","personIds":["capacity-1","capacity-2"]}
                """);
        assertEquals(2, core.addParticipants(ADMIN, sessionId, "capacity-exact", justEnough).path("items").size());
        assertEquals(0L, store.remainingCapacity(sessionId));
        assertTrue(store.full(sessionId));
        assertThrows(ContractProblemException.class, () -> core.addParticipants(ADMIN, sessionId, "capacity-full", body("""
                {"source":"PERSON_SELECTION","personIds":["capacity-3"]}
                """)));
        assertTrue(store.existingParticipantIds(sessionId, List.of()).isEmpty());
    }

    @Test
    void recognizesCorrectsAndRevokesOnceThenUsesExactScoresAndReportSnapshot() throws Exception {
        var activity = item("VOLUNTEERING", "volunteer");
        String session = truth(schedule.createSession(ADMIN, activity, "fixed-session", body("""
                {"title":"场次","date":"%s","attendanceRule":{"mode":"FIXED","minutes":20}}
                """.formatted(day))), "sessionId");
        var roster = body("""
                {"source":"PERSON_SELECTION","personIds":["person-service"]}
                """);
        var assigned = core.addParticipants(ADMIN, session, "roster", roster);
        assertEquals(assigned, core.addParticipants(ADMIN, session, "roster", roster));
        assertEquals("ASSIGNED", assigned.path("items").get(0).path("state").asText());
        var decision = body("""
                {"decisions":[{"personId":"person-service","expectedVersion":"1","outcome":"CONFIRM_CANDIDATE"}]}
                """);
        assertThrows(ContractProblemException.class, () -> core.recognize(DENIED_ADMIN, session, "wrong-scope", decision));
        when(people.historicallyBound(PERSON, ADMIN)).thenReturn(true);
        assertEquals("/problems/points-self-review-forbidden", assertThrows(ContractProblemException.class,
                () -> core.recognize(ADMIN, session, "self", decision)).getType());
        when(people.historicallyBound(PERSON, ADMIN)).thenReturn(false);
        var recognized = core.recognize(ADMIN, session, "recognize", decision).path("items").get(0);
        String record = truth(recognized, "recordId");
        assertEquals("20", JSON.valueToTree(PointsSummaryResponse.from(points.summary(USER, planId, day, day))).at("/projects/0/minutes").asText());
        assertEquals("0.17", JSON.valueToTree(PointsSummaryResponse.from(points.summary(USER, planId, day, day))).at("/totalPoints").asText());
        assertEquals("/problems/service-stale-version", assertThrows(ContractProblemException.class,
                () -> core.recognize(ADMIN, session, "recognize-again", decision)).getType());

        String report = truth(reports.create(ADMIN, "report", body("""
                {"planId":"%s","organizationId":"org-service","recordBasis":"ORIGIN_ORGANIZATION","rosterBasis":"CURRENT_MEMBERS",
                 "period":{"from":"%s","through":"%s"}}
                """.formatted(planId, day, day))), "reportId");
        assertTrue(store.affectedReports(ORG, List.of(planId), List.of(new ServiceHoursMapper.CreditPeriod(day, day))).contains(report));
        assertFalse(store.affectedReports(ORG, List.of(planId), List.of(
                new ServiceHoursMapper.CreditPeriod(day.minusDays(2), day.minusDays(1)),
                new ServiceHoursMapper.CreditPeriod(day.plusDays(1), day.plusDays(2)))).contains(report));
        var correction = body("""
                {"action":"CORRECT","expectedVersion":"1","minutes":60,"reason":"人工复核"}
                """);
        assertEquals(60, core.changeRecord(ADMIN, record, "correct", correction).at("/record/minutes").asInt());
        assertEquals("0.17", JSON.valueToTree(reports.rows(ADMIN, report, 50, null))
                .at("/items/0/totalPoints").asText());
        assertEquals("0.50", JSON.valueToTree(PointsSummaryResponse.from(points.summary(USER, planId, day, day))).at("/totalPoints").asText());
        assertEquals(3, core.changeRecord(ADMIN, record, "revoke", body("""
                {"action":"REVOKE","expectedVersion":"2","reason":"事实不成立"}
                """)).path("revisions").size());
        assertEquals("0.00", JSON.valueToTree(PointsSummaryResponse.from(points.summary(USER, planId, day, day))).at("/totalPoints").asText());
        assertNotNull(reports.export(ADMIN, report));
    }

    @Test
    void manualBatchReadsOneHistoricalRosterAndRollsBackWhenLaterPersonIsIneligible() throws Exception {
        var item = item("VOLUNTEERING", "shared-membership-item");
        var date = day.minusDays(10);
        var sessionId = truth(schedule.createSession(ADMIN, item, "shared-membership-session", body("""
                {"title":"历史名单","date":"%s","attendanceRule":{"mode":"MANUAL"}}
                """.formatted(date))), "sessionId");
        var records = body("""
                {"records":[{"personId":"person-service","minutes":20,"reason":"已复核"},
                            {"personId":"outside-person","minutes":15,"reason":"复核"}]}
                """);
        clearInvocations(people);
        var failure = assertThrows(ContractProblemException.class,
                () -> core.register(ADMIN, sessionId, "outside-roster", records));
        assertEquals(404, failure.getStatus().value());
        verify(people).historicalMembers(ORG, start(date), start(date.plusDays(1)));
        assertNull(store.participant(sessionId, PERSON));
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM service_record WHERE session_id=?", Integer.class, sessionId));
    }

    @Test
    void previewsAndCommitsAStandardWorkbookThenFindsOriginalSource() throws Exception {
        LocalDate date = day.minusDays(10);
        String duty = item("DUTY_SERVICE", "scheduled-duty");
        String session = truth(schedule.createSession(ADMIN, duty, "duty-session", body("""
                {"title":"值班","date":"%s","attendanceRule":{"mode":"MANUAL"}}
                """.formatted(date))), "sessionId");
        core.addParticipants(ADMIN, session, "duty-roster", body("""
                {"source":"PERSON_SELECTION","personIds":["person-service"]}
                """));
        byte[] book = standardBook(date);
        var preview = imports.preview(ADMIN, "spreadsheet", book, "STANDARD", ORG, null, session);
        assertEquals(preview, imports.preview(ADMIN, "spreadsheet", book, "STANDARD", ORG, null, session));
        assertEquals("0.00", JSON.valueToTree(PointsSummaryResponse.from(points.summary(USER, planId, date, date))).at("/totalPoints").asText());
        String importId = truth(preview, "importId");
        var row = JSON.valueToTree(imports.rows(ADMIN, importId, 50, null)).at("/items/0");
        assertEquals("NEW", truth(row, "status"));
        var selection = body("""
                {"expectedVersion":"1","rowIds":["%s"]}
                """.formatted(truth(row, "rowId")));
        var committed = imports.commit(ADMIN, importId, "commit", selection);
        assertEquals(committed, imports.commit(ADMIN, importId, "commit", selection));
        assertEquals("IMPORT", committed.at("/records/0/source").asText());
        assertEquals(session, committed.at("/records/0/sessionId").asText());
        assertEquals("1.00", JSON.valueToTree(PointsSummaryResponse.from(points.summary(USER, planId, date, date))).at("/totalPoints").asText());
        var duplicate = imports.preview(ADMIN, "spreadsheet-repeat", book, "STANDARD", ORG, null, null);
        assertEquals("EXISTS", JSON.valueToTree(imports.rows(ADMIN, truth(duplicate, "importId"), 50, null))
                .at("/items/0/status").asText());
    }

    private static byte[] standardBook(LocalDate date) throws Exception {
        try (var workbook = new XSSFWorkbook(); var output = new ByteArrayOutputStream()) {
            var sheet = workbook.createSheet("Detail");
            String[] header = {"studentNumber", "category", "title", "date", "minutes"};
            var headings = sheet.createRow(0);
            for (int i = 0; i < header.length; i++) headings.createCell(i).setCellValue(header[i]);
            var row = sheet.createRow(1);
            row.createCell(0).setCellValue("00123");
            row.createCell(1).setCellValue("DUTY_SERVICE");
            row.createCell(2).setCellValue("值班");
            row.createCell(3).setCellValue(date.toString());
            row.createCell(4).setCellValue(180);
            workbook.write(output);
            return output.toByteArray();
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"SOURCE_STUDENT_NUMBER", "EXACT_NAME_CLASS"})
    void verifiesAndCommitsHistoricalServicesWithoutMembership(String lookup) throws Exception {
        boolean byName = "EXACT_NAME_CLASS".equals(lookup);
        var date = day.minusYears(byName ? 6 : 5);
        when(people.historicalMembers(eq(ORG), any(), any())).thenReturn(List.of());
        when(people.registeredClass(PERSON)).thenReturn("一班");
        when(people.serviceImportPersonByNameAndClass("人员", "一班")).thenReturn(PERSON);
        var preview = byName
                ? imports.preview(ADMIN, "preview-history-name", legacyDutyBook(180), "LEGACY_DUTY", ORG,
                        JSON.createObjectNode().put("from", date.toString()).put("through", date.toString()), null)
                : imports.preview(ADMIN, "preview-history-student", standardBook(date), "STANDARD", ORG, null, null);
        String importId = truth(preview, "importId");
        var row = JSON.valueToTree(imports.rows(ADMIN, importId, 50, null)).at("/items/0");
        String rowId = truth(row, "rowId");
        assertEquals("UNMATCHED_PERSON", truth(row, "status"));
        String name = byName ? "人员" : null;
        String majorClass = byName ? "一班" : null;
        var options = JSON.valueToTree(imports.personOptions(ADMIN, importId, rowId, null, 50, null, lookup, name, majorClass));
        assertEquals(PERSON, options.at("/items/0/personId").asText());
        when(people.historicallyBound(PERSON, ADMIN)).thenReturn(true);
        assertTrue(JSON.valueToTree(imports.personOptions(ADMIN, importId, rowId, null, 50, null, lookup, name, majorClass))
                .path("items").isEmpty());
        when(people.historicallyBound(PERSON, ADMIN)).thenReturn(false);

        var verification = JSON.createObjectNode().put("lookup", lookup).put("sourceReference", "原始签到表第2行");
        if (byName) verification.put("exactName", name).put("majorClass", majorClass);
        var resolution = JSON.createObjectNode().put("expectedVersion", "1");
        var selection = resolution.putArray("rows").addObject().put("rowId", rowId).put("personId", "wrong-person");
        selection.set("manualVerification", verification);
        imports.resolve(ADMIN, importId, "verify-wrong", resolution);
        var unmatched = store.importRow(importId, rowId);
        assertEquals("UNMATCHED_PERSON", JSON.readTree(unmatched.representation()).path("status").asText());
        assertNull(unmatched.verificationReference());
        resolution.put("expectedVersion", "2");
        selection.put("personId", PERSON);
        var resolved = imports.resolve(ADMIN, importId, "verify-history", resolution);
        assertEquals(resolved, imports.resolve(ADMIN, importId, "verify-history", resolution));
        var saved = store.importRow(importId, rowId);
        assertEquals("原始签到表第2行", saved.verificationReference());
        assertEquals(ADMIN, saved.verifiedBy());
        assertNotNull(saved.verifiedAt());

        var committed = imports.commit(ADMIN, importId, "commit-history", body("""
                {"expectedVersion":"3","rowIds":["%s"]}
                """.formatted(rowId)));
        assertEquals(PERSON, committed.at("/records/0/personId").asText());
        assertEquals(rowId, db.queryForObject("SELECT row_id FROM service_import_source WHERE import_id = ?",
                String.class, importId));
        // Verified names and student numbers recognize service, not a membership or a scheduled duty.
        assertEquals(180, committed.at("/records/0/minutes").asInt());
        var item = committed.at("/records/0/itemId").asText();
        var previewCredit = creditPreview(item);
        assertFalse(previewCredit.has("previewId"));
        assertFalse(previewCredit.required("conflicts").isEmpty());
        assertTrue(store.bindings(item).isEmpty());
        assertEquals("0.00", points.summary(USER, planId, date, date).totalPoints());
    }

    @Test
    void approvesProposalAndPersistsOneRecognitionAndNotificationIntent() throws Exception {
        LocalDate date = day.minusDays(20);
        var submission = body("""
                {"organizationId":"org-service","category":"VOLUNTEERING","kind":"MISSING_RECORD",
                 "target":{"kind":"OFFLINE","title":"线下服务","date":"%s"},"claimedMinutes":90,"description":"填写事实"}
                """.formatted(date));
        var proposal = proposals.create(USER, "service-proposal", submission);
        String id = truth(proposal, "proposalId");
        assertEquals("PENDING", truth(proposal, "status"));
        assertEquals("/problems/service-duplicate-record", assertThrows(ContractProblemException.class,
                () -> proposals.create(USER, "duplicate-proposal", submission)).getType());
        var approval = body("""
                {"decision":"APPROVE","minutes":60,"reason":"依据已核对"}
                """);
        var approved = proposals.review(ADMIN, id, "approve", approval);
        assertEquals(approved, proposals.review(ADMIN, id, "approve", approval));
        assertEquals("APPROVED", truth(approved, "status"));
        verify(notifications).enqueue(eq(id), eq(PERSON), eq("APPROVED"), any());
        creditOffline(store.record(approved.at("/resolution/recordId").asText()).itemId());
        assertEquals("0.50", JSON.valueToTree(PointsSummaryResponse.from(points.summary(USER, planId, date, date))).at("/totalPoints").asText());
        assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM service_record_revision WHERE proposal_id = ?", Integer.class, id));
    }

    private static byte[] legacyDutyBook(int minutes) throws Exception {
        try (var workbook = new XSSFWorkbook(); var output = new ByteArrayOutputStream()) {
            var sheet = workbook.createSheet("值班核对");
            var header = sheet.createRow(0);
            header.createCell(0).setCellValue("姓名");
            header.createCell(1).setCellValue("班级");
            header.createCell(2).setCellValue("第1次值班时长/min");
            var detail = sheet.createRow(1);
            detail.createCell(0).setCellValue("待核对");
            detail.createCell(1).setCellValue("一班");
            detail.createCell(2).setCellValue(minutes);
            workbook.write(output);
            return output.toByteArray();
        }
    }

    @Test
    void outOfScopePersonStaysUnmatchedAndEligibleReplacementCanBeCommitted() throws Exception {
        LocalDate periodStart = day.minusDays(15);
        LocalDate periodEnd = day.minusDays(12);
        byte[] book = legacyDutyBook(45);
        var preview = imports.preview(ADMIN, "preview-person-selection", book, "LEGACY_DUTY", ORG, body("""
                {"from":"%s","through":"%s"}
                """.formatted(periodStart, periodEnd)), null);
        String importId = truth(preview, "importId");
        var row = JSON.valueToTree(imports.rows(ADMIN, importId, 50, null)).at("/items/0");
        String rowId = truth(row, "rowId");
        assertEquals("UNMATCHED_PERSON", truth(row, "status"));
        when(people.historicalMemberOptions(ORG, start(periodStart),
                start(periodEnd.plusDays(1)), ADMIN, "人员", 0, 51))
                .thenReturn(List.of(new HistoricalMemberOption(PERSON, "人员", "一班")));
        var options = JSON.valueToTree(imports.personOptions(ADMIN, importId, rowId, " 人员 ", 50, null, null, null, null));
        assertEquals(PERSON, options.at("/items/0/personId").asText());
        assertEquals("一班", options.at("/items/0/majorClass").asText());
        assertEquals(404, assertThrows(ContractProblemException.class,
                () -> imports.personOptions(ADMIN, importId, "other-batch-row", null, 50, null, null, null, null)).getStatus().value());
        assertEquals(403, assertThrows(ContractProblemException.class,
                () -> imports.personOptions(DENIED_ADMIN, importId, rowId, null, 50, null, null, null, null)).getStatus().value());

        var rejectedSelection = body("""
                {"expectedVersion":"1","rows":[{"rowId":"%s","personId":"person-outside"}]}
                """.formatted(rowId));
        var rejected = imports.resolve(ADMIN, importId, "outside-person-selection", rejectedSelection);
        assertEquals("2", truth(rejected, "version"));
        assertEquals(rejected, imports.resolve(ADMIN, importId, "outside-person-selection", rejectedSelection));
        var unresolved = JSON.valueToTree(imports.rows(ADMIN, importId, 50, null)).at("/items/0");
        assertEquals("UNMATCHED_PERSON", truth(unresolved, "status"));
        assertFalse(unresolved.has("personId"));
        assertTrue(truth(unresolved, "reason").contains("原始服务名单"));
        assertEquals("/problems/service-import-not-committable", assertThrows(ContractProblemException.class,
                () -> imports.commit(ADMIN, importId, "commit-unmatched", body("""
                        {"expectedVersion":"2","rowIds":["%s"]}
                        """.formatted(rowId)))).getType());

        var resolved = imports.resolve(ADMIN, importId, "eligible-person-selection", body("""
                {"expectedVersion":"2","rows":[{"rowId":"%s","personId":"%s"}]}
                """.formatted(rowId, PERSON)));
        var recognized = imports.commit(ADMIN, importId, "commit-resolved", body("""
                {"expectedVersion":"%s","rowIds":["%s"]}
                """.formatted(truth(resolved, "version"), rowId)));
        assertEquals(PERSON, recognized.at("/records/0/personId").asText());
        assertEquals(45, recognized.at("/records/0/minutes").asInt());
        assertEquals("/problems/service-import-not-committable", assertThrows(ContractProblemException.class,
                () -> imports.personOptions(ADMIN, importId, rowId, null, 50, null, null, null, null)).getType());
        verify(people, atLeastOnce()).importMembers(ORG, start(periodStart),
                start(periodEnd.plusDays(1)));
    }

    @Test
    void candidateQueryUsesHistoricalMembershipAndExcludesPriorOperatorBinding() {
        var from = start(day.minusDays(50));
        var until = from.plusDays(1);
        db.update("""
                INSERT INTO person_foundation_event(id, aggregate_type, aggregate_id, aggregate_version, operation,
                    after_json, operator_user_id, recorded_at, reason, verification_reference, source, receipt_id)
                VALUES ('import-scope-event', 'ORGANIZATION', 'import-scope-org', 1, 'fixture', JSON_OBJECT(),
                    ?, ?, 'fixture', 'fixture', 'LOCAL_MANUAL', 'import-scope-receipt')
                """, ADMIN, until.plusDays(1));
        for (String organization : List.of("import-scope-org", "import-other-org")) {
            db.update("""
                    INSERT INTO person_organization(id, name, description, status, revision, created_at, updated_at,
                        last_change_id, type)
                    VALUES (?, ?, 'fixture', 'ACTIVE', 1, UTC_TIMESTAMP(), UTC_TIMESTAMP(),
                        'import-scope-event', 'GENERAL_UNIT')
                    """, organization, organization);
        }
        for (String person : List.of("import-eligible", "import-former-self", "import-later", "import-other")) {
            db.update("""
                    INSERT INTO person_profile(id, real_name, status, revision, created_at, updated_at, last_change_id)
                    VALUES (?, '同名人员', 'ACTIVE', 1, UTC_TIMESTAMP(), UTC_TIMESTAMP(), 'import-scope-event')
                    """, person);
            db.update("""
                    INSERT INTO person_membership(id, person_id, organization_id, valid_from, created_event_id, ended_event_id)
                    VALUES (?, ?, ?, ?, 'import-scope-event', ?)
                    """, person, person, person.equals("import-other") ? "import-other-org" : "import-scope-org",
                    person.equals("import-later") ? until : from.minusDays(1),
                    person.equals("import-eligible") ? "import-scope-event" : null);
        }
        db.update("""
                INSERT INTO person_account_binding(id, user_id, person_id, status, revision, started_at,
                    verification_method, source_reference, started_by, ended_at, ended_by, end_reason)
                VALUES ('import-prior-binding', ?, 'import-former-self', 'ENDED', 2, ?, 'ADMIN_MANUAL',
                    'fixture', ?, ?, ?, 'fixture')
                """, ADMIN, from.minusDays(1), ADMIN, until, ADMIN);
        db.update("UPDATE person_profile SET admission_year=2024 WHERE id='import-later'");
        var years = personBusinessMapper.admissionYears(List.of("import-later", "import-eligible", "missing"));
        assertEquals(1, years.size());
        assertEquals("import-later", years.get(0).personId());
        assertEquals(2024, years.get(0).year());
        var all = personBusinessMapper.importMembers("import-scope-org", from, until);
        assertEquals(java.util.Set.of("import-eligible", "import-former-self"), all.stream()
                .map(HistoricalMemberOption::personId).collect(java.util.stream.Collectors.toSet()));
        var suggestions = personBusinessMapper.historicalMemberOptions("import-scope-org", from, until,
                ADMIN, "同名", 0, 51);
        assertEquals(List.of("import-eligible"), suggestions.stream().map(HistoricalMemberOption::personId).toList());
        db.update("""
                INSERT INTO person_major_class_registration(person_id, major_class, last_action, source_kind,
                    source_reference, confirmed_by, confirmed_at, revision)
                VALUES ('import-later', '一班', 'SET', 'ADMIN_REGISTRATION', 'fixture', ?, UTC_TIMESTAMP(), 1)
                """, ADMIN);
        assertEquals(List.of("import-later"), personBusinessMapper.serviceImportPeopleByNameAndClass("同名人员", "一班"));
        assertTrue(personBusinessMapper.serviceImportPeopleByNameAndClass("同名", "一班").isEmpty());
    }

    @Test
    void checkInAndOutDoNotRecognizeTimeAndCancelledSessionsRejectFirstRecognition() throws Exception {
        var item = item("VOLUNTEERING", "checkin-item");
        var now = store.now();
        var starts = now.minusMinutes(2);
        var session = truth(schedule.createSession(ADMIN, item, "checkin-session", body("""
                {"title":"签到场次","date":"%s","attendanceRule":{"mode":"CHECK_IN_OUT","startsAt":"%s","endsAt":"%s"}}
                """.formatted(shanghaiDate(starts), wireTime(starts),
                wireTime(now.plusMinutes(5))))), "sessionId");
        core.addParticipants(ADMIN, session, "checkin-roster",
                body("{\"source\":\"PERSON_SELECTION\",\"personIds\":[\"person-service\"]}"));
        assertThrows(ContractProblemException.class, () -> core.check(USER, session, "before-checkin", true));
        var checkedIn = core.check(USER, session, "checkin", false);
        assertEquals(checkedIn, core.check(USER, session, "checkin", false));
        assertFalse(checkedIn.at("/participation/checkInAt").isMissingNode());
        // Advance the fixture's accepted event time without waiting a minute in the test.
        db.update("UPDATE service_participant SET check_in_at = ? WHERE session_id = ?", now.minusSeconds(75), session);
        var checkedOut = core.check(USER, session, "checkout", true);
        assertEquals(1, checkedOut.at("/participation/candidateMinutes").asInt());
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM service_record WHERE session_id = ?", Integer.class, session));
        schedule.cancelSession(ADMIN, session, "cancel-checkin");
        assertEquals("/problems/service-state-conflict", assertThrows(ContractProblemException.class,
                () -> core.recognize(ADMIN, session, "recognize-cancelled", body("""
                        {"decisions":[{"personId":"person-service","expectedVersion":"3","outcome":"CONFIRM_CANDIDATE"}]}
                        """))).getType());
    }

    @Test
    void socialPracticeWithoutDurationContributesOnceAndCanBeCorrected() throws Exception {
        var date = day.minusDays(55);
        var record = core.registerStandalone(ADMIN, "social-practice-no-duration", body("""
                {"organizationId":"org-service","personId":"person-service","category":"SOCIAL_PRACTICE",
                 "title":"社会实践","date":"%s","reason":"签到表确认"}
                """.formatted(date)));
        assertFalse(record.has("minutes"));
        creditOffline(truth(record, "itemId"));
        assertEquals("1.00", points.summary(USER, planId, date, date).totalPoints());
        core.changeRecord(ADMIN, truth(record, "recordId"), "social-practice-correction", body("""
                {"action":"CORRECT","expectedVersion":"1","minutes":150,"reason":"补充确认时长"}
                """));
        assertEquals("1.25", points.summary(USER, planId, date, date).totalPoints());
    }

    @Test
    void competingAwardClaimsShareOneEffectiveRecordAndPointsContribution() throws Exception {
        var date = day.minusDays(56);
        var submitted = body("""
                {"organizationId":"org-service","plan":{"planId":"%s","revisionId":"%s"},"eventName":"程序设计",
                 "organizer":"学校","edition":"第一届","claimedAward":"SCHOOL","description":"参赛材料","fileIds":["file-fixture"]}
                """.formatted(planId, revisionId));
        var first = claims.create(USER, "competition-submit-one", submitted);
        assertEquals(first, claims.create(USER, "competition-submit-one", submitted));
        var approval = body("""
                {"decision":"APPROVE","expectedVersion":"1","edition":{"organizationId":"org-service","name":"程序设计",
                 "organizer":"学校","edition":"第一届"},"award":"SCHOOL","reason":"核对奖项","occurredOn":"%s"}
                """.formatted(date));
        var approved = claims.review(ADMIN, truth(first, "claimId"), "competition-approve-one", approval);
        assertEquals("1.00", points.summary(USER, planId, date, date).totalPoints());
        var second = claims.create(USER, "competition-submit-two", submitted);
        ((com.fasterxml.jackson.databind.node.ObjectNode) approval).put("award", "PROVINCIAL");
        var improved = claims.review(ADMIN, truth(second, "claimId"), "competition-approve-two", approval);
        assertEquals(truth(approved, "recordId"), truth(improved, "recordId"));
        var competition = session.getMapper(cn.jualn.miniapp.module.points.mapper.CompetitionMapper.class);
        var history = competition.histories(List.of(truth(approved, "recordId"), "missing"));
        assertEquals(2, history.size());
        assertEquals("SCHOOL", JSON.readTree(history.get(0).representation()).path("award").asText());
        assertEquals("PROVINCIAL", JSON.readTree(history.get(1).representation()).path("award").asText());
        assertEquals("2.00", points.summary(USER, planId, date, date).totalPoints());
        verify(notifications).enqueueCompetition(eq(truth(second, "claimId")), eq(PERSON), eq("APPROVED"), any());
    }

    @Test
    void learningReviewUpdatesOnePlanContributionAndRetainsItsIdentity() {
        long task = 700000001L;
        var date = day.minusDays(60);
        db.update("""
                INSERT INTO learning_task (id,title,description,requirements,review_required,first_deadline,
                    status,created_by,created_at,updated_at,published_at)
                VALUES (?, '积分学习任务', '', JSON_OBJECT(), TRUE, UTC_TIMESTAMP(), 'PUBLISHED', ?, UTC_TIMESTAMP(), UTC_TIMESTAMP(), UTC_TIMESTAMP())
                """, task, ADMIN);
        var transactions = new org.springframework.transaction.support.TransactionTemplate(new DataSourceTransactionManager(data));
        transactions.executeWithoutResult(status -> learning.update(new CreditUpdate(planId, revisionId, PERSON, task, 700000002L,
                700000003L, date.minusDays(1), date.plusDays(1), "PENDING_REVIEW", true, null, date, false)));
        var entry = transactions.execute(status -> learning.entry(planId, 700000002L));
        assertEquals("PENDING", entry.state());
        assertEquals(date, entry.creditedOn());
        assertEquals(date.minusDays(1), entry.scopePeriod().from());
        assertEquals(date.plusDays(1), entry.scopePeriod().through());
        transactions.executeWithoutResult(status -> learning.update(new CreditUpdate(planId, revisionId, PERSON, task, 700000002L,
                700000003L, date.minusDays(1), date.plusDays(1), "APPROVED", true, null, date, false)));
        assertEquals("1.00", points.summary(USER, planId, date, date).totalPoints());
        transactions.executeWithoutResult(status -> learning.update(new CreditUpdate(planId, revisionId, PERSON, task, 700000002L,
                700000004L, date.minusDays(1), date.plusDays(1), "APPROVED", true, null, date, false)));
        assertEquals(entry.entryId(), transactions.execute(status -> learning.entry(planId, 700000002L)).entryId());
        assertEquals("1.00", points.summary(USER, planId, date, date).totalPoints());
        assertEquals("0.00", points.summary(USER, planId, date.minusDays(1), date.minusDays(1)).totalPoints());
        assertEquals("0.00", points.summary(USER, planId, date.plusDays(1), date.plusDays(1)).totalPoints());
        assertEquals("1.00", points.summary(USER, planId, date.minusDays(1), date.plusDays(1)).totalPoints());
        transactions.executeWithoutResult(status -> learning.revoke(planId, 700000002L, "复核撤回"));
        assertEquals("0.00", points.summary(USER, planId, date, date).totalPoints());
    }

    @Test
    void organizationDiscoveryUsesRequestedDutyAndIncludesAuthorizedHistory() throws Exception {
        String newOrg = "org-discovery-new";
        String historyOrg = "org-discovery-history";
        String inactiveOrg = "org-discovery-inactive";
        when(people.allOrganizations()).thenReturn(List.of(ORG, newOrg, historyOrg, inactiveOrg, ORG));
        when(people.organizationFact(ORG)).thenReturn(new OrganizationFact(ORG, "A", "ACTIVE"));
        when(people.organizationFact(newOrg)).thenReturn(new OrganizationFact(newOrg, "A", "ACTIVE"));
        when(people.organizationFact(historyOrg)).thenReturn(new OrganizationFact(historyOrg, "B", "INACTIVE"));
        when(people.organizationFact(inactiveOrg)).thenReturn(new OrganizationFact(inactiveOrg, "C", "INACTIVE"));

        plans.create(ADMIN, "history-policy", JSON.createObjectNode().put("organizationId", historyOrg).put("name", "历史方案"));
        db.update("""
                INSERT INTO points_competition_claim
                    (id,organization_id,person_id,status,version,submitted_at,representation)
                VALUES (UUID(),?,?,'CLOSED',2,UTC_TIMESTAMP(6),JSON_OBJECT())
                """, historyOrg, PERSON);

        long scoped = 92L;
        grant(scoped, scopeGrant("policy", ServiceHoursAuthorization.Duty.POINTS_POLICY_MANAGE, newOrg),
                scopeGrant("competition", ServiceHoursAuthorization.Duty.POINTS_COMPETITION_REVIEW, historyOrg));
        assertEquals(List.of(newOrg), organizationIds(reports.organizations(scoped, "POINTS_POLICY_MANAGE", 50, null)));
        assertEquals(List.of(historyOrg), organizationIds(reports.organizations(scoped, "POINTS_COMPETITION_REVIEW", 50, null)));
        assertEquals(403, assertThrows(ContractProblemException.class,
                () -> reports.organizations(scoped, "POINTS_CLASSIFICATION_REVIEW", 50, null)).getStatus().value());

        var first = reports.organizations(ADMIN, "POINTS_POLICY_MANAGE", 1, null);
        assertEquals(List.of(newOrg), organizationIds(first));
        assertEquals(List.of(newOrg, ORG, historyOrg), organizationIds(
                reports.organizations(ADMIN, "POINTS_POLICY_MANAGE", 50, null)));
        assertEquals(List.of(ORG), organizationIds(
                reports.organizations(ADMIN, "POINTS_POLICY_MANAGE", 1, first.nextCursor())));
        assertEquals(List.of(ORG, historyOrg), organizationIds(reports.organizations(ADMIN, "POINTS_COMPETITION_REVIEW", 50, null)));

        when(people.organizationFact(newOrg)).thenReturn(null);
        assertEquals(503, assertThrows(ContractProblemException.class,
                () -> reports.organizations(scoped, "POINTS_POLICY_MANAGE", 50, null)).getStatus().value());
    }

    @Test
    void classificationDiscoveryFiltersBeforePaginationAndNeverGrantsPlanDetails() throws Exception {
        String origin = "org-discovery-classification";
        when(people.organizationFact(origin)).thenReturn(new OrganizationFact(origin, "归类历史组织", "INACTIVE"));
        when(people.historicalMembers(eq(origin), any(), any())).thenReturn(List.of(PERSON));
        String first = discoveryPlan(origin, "待归类", false);
        String second = discoveryPlan(origin, "已归类", false);
        String hidden = discoveryPlan(origin, "规则已自动处理", true);
        plans.create(ADMIN, id(), JSON.createObjectNode().put("organizationId", origin).put("name", "未启用方案"));
        for (String category : List.of("VOLUNTEERING", "SOCIAL_PRACTICE")) {
            var request = JSON.createObjectNode().put("organizationId", origin).put("category", category)
                    .put("title", "同源活动").put("activityId", "313");
            request.set("credit", credit(first, second, hidden));
            String item = truth(schedule.createItem(ADMIN, id(), request), "itemId");
            String session = truth(schedule.createSession(ADMIN, item, id(), body("""
                    {"title":"同源场次","date":"%s","attendanceRule":{"mode":"MANUAL"}}
                    """.formatted(day))), "sessionId");
            core.register(ADMIN, session, id(), body("""
                    {"records":[{"personId":"%s","minutes":120,"reason":"核对签到记录"}]}
                    """.formatted(PERSON)));
        }
        var pending = JSON.valueToTree(PointsEntryResponse.from(points.adminEntries(ADMIN, second, day, day, "PENDING", 50, null))).at("/items/0");
        var request = JSON.createObjectNode().put("expectedVersion", pending.path("version").asText())
                .put("project", "VOLUNTEERING").put("reason", "核实为同一活动");
        request.set("source", pending.path("source"));
        request.set("revision", pending.path("plan"));
        classification.classify(ADMIN, pending.path("entryId").asText(), id(), request);
        plans.retire(ADMIN, second, id());

        long reviewer = 93L;
        grant(reviewer, scopeGrant("classification", ServiceHoursAuthorization.Duty.POINTS_CLASSIFICATION_REVIEW, origin),
                scopeGrant("policy-elsewhere", ServiceHoursAuthorization.Duty.POINTS_POLICY_MANAGE, ORG));
        assertEquals(List.of(origin), organizationIds(reports.organizations(reviewer, "POINTS_CLASSIFICATION_REVIEW", 50, null)));
        var authorized = List.of(first, second).stream().sorted().toList();
        var page = plans.list(reviewer, origin, 1, null);
        assertEquals(authorized.get(0), JSON.valueToTree(page).at("/items/0/planId").asText());
        var next = plans.list(reviewer, origin, 1, (String) page.get("nextCursor"));
        assertEquals(authorized.get(1), JSON.valueToTree(next).at("/items/0/planId").asText());
        assertNull(next.get("nextCursor"));
        assertEquals(404, assertThrows(ContractProblemException.class, () -> plans.get(reviewer, first)).getStatus().value());
        assertEquals(404, assertThrows(ContractProblemException.class, () -> plans.revisions(reviewer, first, 50, null)).getStatus().value());
        assertEquals(2, JSON.valueToTree(PointsEntryResponse.from(points.adminEntries(reviewer, first, day, day, "PENDING", 50, null))).path("items").size());
        assertEquals(2, JSON.valueToTree(PointsEntryResponse.from(points.adminEntries(reviewer, second, day, day, null, 50, null))).path("items").size());
        assertEquals(0, JSON.valueToTree(PointsEntryResponse.from(points.adminEntries(reviewer, hidden, day, day, null, 50, null))).path("items").size());
        long classificationOnly = 94L;
        grant(classificationOnly, scopeGrant("classification", ServiceHoursAuthorization.Duty.POINTS_CLASSIFICATION_REVIEW, origin));
        assertEquals(2, JSON.valueToTree(plans.list(classificationOnly, null, 50, null)).path("items").size());
        assertEquals(403, assertThrows(ContractProblemException.class,
                () -> plans.get(classificationOnly, first)).getStatus().value());
    }

    private static ObjectNode planRevision(String json) throws Exception {
        var revision = (ObjectNode) body(json);
        revision.putObject("settings")
                .put("volunteerEvidence", "VERIFIED_ATTENDANCE")
                .put("dutyEvidence", "SCHEDULE_AND_ATTENDANCE")
                .put("recognitionWorkdays", 3)
                .put("awardPeriod", "PARTICIPATION_DATE")
                .put("learningDeadline", "ON_TIME_ONLY");
        return revision;
    }

    private String discoveryPlan(String organization, String name, boolean automatic) throws Exception {
        String plan = truth(plans.create(ADMIN, id(), JSON.createObjectNode().put("organizationId", organization).put("name", name)), "planId");
        var rules = planRevision("""
                {"expectedVersion":"1","effectiveFrom":"%s","historyVisibility":"MEMBERSHIP_PERIOD_ONLY",
                 "rules":[{"project":"VOLUNTEERING","kind":"AGGREGATE_MINUTES","minutesPerPoint":120},
                          {"project":"SOCIAL_PRACTICE","kind":"PER_OCCURRENCE","basePoints":"1.00",
                           "thresholdMinutes":120,"minutesPerPoint":120,"maxPoints":"2.00"}],
                 "classificationRules":[]}
                """.formatted(day.minusDays(1)));
        if (automatic) {
            rules.putArray("classificationRules").addObject().put("resolution", "ALLOW_BOTH")
                    .putArray("projects").add("VOLUNTEERING").add("SOCIAL_PRACTICE");
        }
        plans.publish(ADMIN, plan, id(), rules);
        return plan;
    }

    private void grant(long actor, RbacModels.Grant... scopes) {
        when(current.current(actor)).thenReturn(new RbacModels.Decision(actor, RbacModels.Source.ASSIGNMENT,
                "version", "catalog", store.now(), true, List.of(scopes)));
    }

    private static String permission(ServiceHoursAuthorization.Duty duty) {
        return (String) org.springframework.test.util.ReflectionTestUtils.getField(duty, "permission");
    }

    private static RbacModels.Grant scopeGrant(String id, ServiceHoursAuthorization.Duty duty, String organization) {
        return new RbacModels.Grant(id, duty.name() + "_V1", "POINTS", "GLOBAL", List.of(permission(duty)), null,
                duty.name(), new cn.jualn.miniapp.module.authorization.model.UnifiedModels.Target("ORGANIZATION", null, organization));
    }

    private static List<String> organizationIds(PageResult<PointsReports.OrganizationOption> page) {
        var result = new ArrayList<String>();
        JSON.valueToTree(page).path("items").forEach(row -> result.add(row.path("organizationId").asText()));
        return result;
    }

    @Test
    void realMvcServesPointsAndCategorySpecificProposalApprovals() throws Exception {
        var mvc = org.springframework.test.web.servlet.setup.MockMvcBuilders
                .standaloneSetup(new ServiceHoursController(core, schedule, recordQueries), new PointsQueryController(points, classification),
                        new ServiceProposalController(proposals, new PointsMaterialIntake(proposals, mock(PointMaterialService.class))))
                .setMessageConverters(new org.springframework.http.converter.json.MappingJackson2HttpMessageConverter(JSON))
                .setControllerAdvice(new cn.jualn.miniapp.common.exception.GlobalExceptionHandler())
                .build();
        var date = day.minusDays(30);
        var evidence = new ArrayList<Map<String,Object>>();
        String resource = "/v1/admin/points/service-records";
        UserContext.setUserId(ADMIN);
        var creation = mvc.perform(post(resource).with(adminRequest()).header("Idempotency-Key", "mvc-standalone")
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON).content("""
                                {"organizationId":"org-service","personId":"person-service","category":"VOLUNTEERING",
                                 "title":"现场服务","date":"%s","minutes":120,"reason":"核对确认"}
                                """.formatted(date)))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.minutes").value(120)).andReturn();
        evidence.add(responseEvidence(creation));
        creditOffline(truth(JSON.readTree(creation.getResponse().getContentAsByteArray()), "itemId"));

        UserContext.setUserId(USER);
        var summary = mvc.perform(get("/v1/users/me/points/plans/" + planId + "/summary").param("from", date.toString())
                        .param("through", date.toString()))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.totalPoints").value("1.00")).andReturn();
        evidence.add(responseEvidence(summary));
        var historical = mvc.perform(get("/v1/users/me/points/service-records").param("from", date.toString())
                        .param("through", date.toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].personId").value(PERSON)).andReturn();
        evidence.add(responseEvidence(historical));
        for (String category : List.of("SOCIAL_PRACTICE", "VOLUNTEERING", "DUTY_SERVICE")) {
            verifyProposalApproval(mvc, evidence, date.minusDays(1), category);
        }
        java.nio.file.Files.writeString(java.nio.file.Path.of("target/service-hours-http.json"),
                JSON.writeValueAsString(evidence));
    }

    private void verifyProposalApproval(org.springframework.test.web.servlet.MockMvc mvc,
                                        List<Map<String,Object>> evidence, LocalDate date, String category) throws Exception {
        boolean attendanceOnly = "SOCIAL_PRACTICE".equals(category);
        UserContext.setUserId(USER);
        var submission = body("""
                {"organizationId":"org-service","category":"%s","kind":"MISSING_RECORD",
                 "target":{"kind":"OFFLINE","title":"出席核对","date":"%s"},"description":"已核对出席事实"}
                """.formatted(category, date));
        if (!attendanceOnly) ((com.fasterxml.jackson.databind.node.ObjectNode) submission).put("claimedMinutes", 90);
        var proposal = proposals.create(USER, "mvc-proposal-" + category, submission);
        String proposalId = truth(proposal, "proposalId");
        String path = "/v1/admin/points/service-proposals/" + proposalId;
        String reviewKey = "mvc-approve-" + category;
        String decision = """
                {"decision":"APPROVE","reason":"出席依据已核对"}
                """;
        UserContext.setUserId(ADMIN);
        if (!attendanceOnly) {
            var invalid = mvc.perform(post(path + "/decisions").with(adminRequest()).header("Idempotency-Key", reviewKey)
                            .contentType(org.springframework.http.MediaType.APPLICATION_JSON).content(decision))
                    .andExpect(status().isBadRequest()).andReturn();
            evidence.add(responseEvidence(invalid));
            assertEquals("PENDING", proposals.get(ADMIN, true, proposalId).status());
            decision = JSON.createObjectNode().put("decision", "APPROVE").put("reason", "时长依据已核对")
                    .put("minutes", 90).toString();
        }

        var result = mvc.perform(post(path + "/decisions").with(adminRequest()).header("Idempotency-Key", reviewKey)
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON).content(decision))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.resolution.recordId").isNotEmpty())
                .andExpect(jsonPath("$.resolution.recordVersion").value("1"));
        if (attendanceOnly) {
            result.andExpect(jsonPath("$.resolution.recognizedMinutes").doesNotHaveJsonPath());
        } else {
            result.andExpect(jsonPath("$.resolution.recognizedMinutes").value(90));
        }
        var approved = result.andReturn();
        evidence.add(responseEvidence(approved));

        UserContext.setUserId(USER);
        var read = mvc.perform(get("/v1/users/me/points/service-proposals/" + proposalId))
                .andExpect(status().isOk()).andReturn();
        evidence.add(responseEvidence(read));
        assertEquals(responseEvidence(approved).get("body"), responseEvidence(read).get("body"));

        var resolution = JSON.readTree(approved.getResponse().getContentAsByteArray()).required("resolution");
        var record = store.record(truth(resolution, "recordId"));
        assertEquals(truth(resolution, "recordVersion"), Long.toString(record.version()));
        assertEquals(attendanceOnly ? null : 90, record.minutes());
    }

    private static Map<String,Object> responseEvidence(org.springframework.test.web.servlet.MvcResult result) throws Exception {
        var request = result.getRequest();
        var response = result.getResponse();
        var record = new LinkedHashMap<String,Object>();
        record.put("method", request.getMethod());
        record.put("path", request.getRequestURI());
        record.put("status", response.getStatus());
        record.put("contentType", response.getContentType());
        record.put("cacheControl", response.getHeader("Cache-Control"));
        record.put("body", JSON.readTree(response.getContentAsByteArray()));
        return record;
    }

    private String item(String category, String key) throws Exception {
        var request = JSON.createObjectNode().put("organizationId", ORG).put("category", category).put("title", "服务事项");
        request.set("credit", credit(planId));
        return truth(schedule.createItem(ADMIN, key, request), "itemId");
    }

    private ObjectNode credit(String... ids) {
        var credit = JSON.createObjectNode().put("enabled", true);
        var revisions = credit.putArray("revisions");
        for (String plan : ids) {
            revisions.addObject().put("planId", plan).put("revisionId", plans.requirePlan(plan, false).latestRevisionId());
        }
        return credit;
    }

    private JsonNode creditPreview(String item) {
        var request = JSON.createObjectNode().put("reason", "核对线下签到及适用制度");
        request.set("credit", credit(planId));
        return credits.change(ADMIN, item, id(), request, false);
    }

    private void creditOffline(String item) {
        assertTrue(store.bindings(item).isEmpty());
        var preview = creditPreview(item);
        assertTrue(preview.required("conflicts").isEmpty());
        var apply = JSON.createObjectNode().put("previewId", truth(preview, "previewId"));
        credits.change(ADMIN, item, id(), apply, true);
        assertEquals(1, store.bindings(item).size());
    }

    private static org.springframework.test.web.servlet.request.RequestPostProcessor adminRequest() {
        return request -> {
            AdminRequestAccess.authenticated(request, ADMIN);
            return request;
        };
    }

    private static JsonNode body(String json) throws Exception { return JSON.readTree(json); }
    private static String truth(JsonNode json, String key) { return json.required(key).asText(); }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(T service) {
        var factory = new ProxyFactory(service);
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(new DataSourceTransactionManager(data),
                new AnnotationTransactionAttributeSource(false)));
        return (T) factory.getProxy();
    }
}
