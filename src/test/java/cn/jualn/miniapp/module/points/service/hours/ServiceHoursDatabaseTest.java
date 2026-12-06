package cn.jualn.miniapp.module.points.service.hours;

import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import cn.jualn.miniapp.common.constant.UserContext;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.activity.service.ActivityServiceAttendanceAccess;
import cn.jualn.miniapp.module.authorization.model.RbacModels;
import cn.jualn.miniapp.module.authorization.service.CurrentAuthorization;
import cn.jualn.miniapp.module.authorization.service.TransactionalAuthorization;
import cn.jualn.miniapp.module.media.service.PointMaterialService;
import cn.jualn.miniapp.module.person.bo.PersonBusinessScopeBO.AccountBinding;
import cn.jualn.miniapp.module.person.bo.PersonBusinessScopeBO.DeliveryBinding;
import cn.jualn.miniapp.module.person.bo.PersonBusinessScopeBO.HistoricalMemberOption;
import cn.jualn.miniapp.module.person.bo.PersonBusinessScopeBO.MemberRef;
import cn.jualn.miniapp.module.person.bo.PersonBusinessScopeBO.OrganizationFact;
import cn.jualn.miniapp.module.person.service.access.PersonAuthorityGate;
import cn.jualn.miniapp.module.person.mapper.PersonBusinessMapper;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.person.service.access.ServiceImportPersonFacts;
import cn.jualn.miniapp.module.person.service.facts.PersonCatalog;
import cn.jualn.miniapp.module.points.service.PointsAcceptancePolicy;
import cn.jualn.miniapp.module.points.controller.ServiceHoursController;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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

import static cn.jualn.miniapp.module.points.service.hours.ServiceHoursProtocol.shanghaiDate;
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
    private PersonBusinessMapper personBusinessMapper;
    private PersonBusinessScopes people;
    private ServiceHoursService core;
    private ServiceHoursReports reports;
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
        assertEquals(3, migration.migrate().migrationsExecuted);
        migration.validate();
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
        factory.setConfiguration(configuration);
        factory.setMapperLocations(new org.springframework.core.io.ClassPathResource("mapper/ServiceHoursMapper.xml"),
                new org.springframework.core.io.ClassPathResource("mapper/PersonBusinessMapper.xml"));
        var session = new org.mybatis.spring.SqlSessionTemplate(java.util.Objects.requireNonNull(factory.getObject()));
        store = session.getMapper(ServiceHoursMapper.class);
        personBusinessMapper = session.getMapper(PersonBusinessMapper.class);
        day = shanghaiDate(store.now()).minusDays(2);
        people = mock(PersonBusinessScopes.class);
        when(people.now()).thenAnswer(invocation -> store.now());
        when(people.organizationFact(ORG)).thenReturn(new OrganizationFact(ORG, "组织", "ACTIVE"));
        when(people.personName(PERSON)).thenReturn("人员");
        when(people.cycle(eq(PERSON), eq(ORG), any())).thenReturn("membership");
        when(people.sameCycle(eq(PERSON), eq(ORG), eq("membership"), any())).thenReturn(true);
        when(people.historicalMembers(eq(ORG), any(), any())).thenReturn(List.of(PERSON));
        when(people.registeredRoster(eq(ORG), any())).thenReturn(List.of(new MemberRef(PERSON, "membership")));
        when(people.trustedBoundPerson(USER)).thenReturn(PERSON);
        when(people.currentAccountBinding(USER)).thenReturn(new AccountBinding(PERSON, "binding"));
        when(people.deliveryBinding(PERSON)).thenReturn(new DeliveryBinding("ACTIVE", USER, "binding"));
        when(people.developmentStage(eq(PERSON), any())).thenReturn("stage");

        var permissions = java.util.Arrays.stream(ServiceHoursAuthorization.Duty.values()).map(d -> d.permission).toList();
        var root = new RbacModels.Grant("root", "ROOT", "AUTHORIZATION", "GLOBAL", List.of("authorization:root-manage"), null);
        var decision = new RbacModels.Decision(ADMIN, RbacModels.Source.ASSIGNMENT, "version", "catalog", store.now(),
                true, List.of(root), List.of(new RbacModels.OwnerCapability("root", "POINTS", "GLOBAL", permissions)));
        var excluded = new RbacModels.Decision(DENIED_ADMIN, RbacModels.Source.ASSIGNMENT, "version", "catalog",
                store.now(), true, List.of(new RbacModels.Grant("wrong", "SERVICE_HOURS_RECOGNIZE_V1", "POINTS",
                "GLOBAL", List.of("points:service-hours-recognize"), null, "SERVICE_HOURS_RECOGNIZE",
                new cn.jualn.miniapp.module.authorization.model.UnifiedModels.Target("ORGANIZATION", null, "other"))));
        var current = mock(CurrentAuthorization.class);
        when(current.current(ADMIN)).thenReturn(decision);
        when(current.current(DENIED_ADMIN)).thenReturn(excluded);
        var auth = mock(TransactionalAuthorization.class);
        when(auth.currentNow(ADMIN)).thenReturn(decision);
        when(auth.currentNow(DENIED_ADMIN)).thenReturn(excluded);
        var authorization = new ServiceHoursAuthorization(current, auth, people);
        core = proxy(new ServiceHoursService(store, authorization, people, mock(ActivityServiceAttendanceAccess.class), JSON));
        reports = proxy(new ServiceHoursReports(store, core, authorization, people, JSON));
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
        proposals = proxy(new ServiceHoursProposals(store, core, authorization, people, catalog, acceptance,
                mock(PointMaterialService.class), notifications, JSON));
    }

    @AfterEach
    void clearUser() { UserContext.clear(); }

    @Test
    void recognizesCorrectsAndRevokesOnceThenUsesExactScoresAndReportSnapshot() throws Exception {
        var activity = item("VOLUNTEERING", "volunteer");
        String session = truth(core.createSession(ADMIN, activity, "fixed-session", body("""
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
        assertEquals("20", JSON.valueToTree(core.summary(USER, day, day)).at("/metrics/volunteeringMinutes").asText());
        assertEquals("0.17", JSON.valueToTree(core.summary(USER, day, day)).at("/metrics/totalPoints").asText());
        assertEquals("/problems/service-stale-version", assertThrows(ContractProblemException.class,
                () -> core.recognize(ADMIN, session, "recognize-again", decision)).getType());

        String report = truth(reports.create(ADMIN, "report", body("""
                {"organizationId":"org-service","recordBasis":"ORIGIN_ORGANIZATION","rosterBasis":"CURRENT_MEMBERS",
                 "period":{"from":"%s","through":"%s"}}
                """.formatted(day, day))), "reportId");
        var correction = body("""
                {"action":"CORRECT","expectedVersion":"1","minutes":60,"reason":"人工复核"}
                """);
        assertEquals(60, core.changeRecord(ADMIN, record, "correct", correction).at("/record/minutes").asInt());
        assertEquals("0.17", JSON.valueToTree(reports.rows(ADMIN, report, 50, null))
                .at("/items/0/metrics/totalPoints").asText());
        assertEquals("0.50", JSON.valueToTree(core.summary(USER, day, day)).at("/metrics/totalPoints").asText());
        assertEquals(3, core.changeRecord(ADMIN, record, "revoke", body("""
                {"action":"REVOKE","expectedVersion":"2","reason":"事实不成立"}
                """)).path("revisions").size());
        assertEquals("0.00", JSON.valueToTree(core.summary(USER, day, day)).at("/metrics/totalPoints").asText());
        assertNotNull(reports.export(ADMIN, report));
    }

    @Test
    void previewsAndCommitsAStandardWorkbookThenFindsOriginalSource() throws Exception {
        LocalDate date = day.minusDays(10);
        byte[] book = standardBook(date);
        var preview = imports.preview(ADMIN, "spreadsheet", book, "STANDARD", ORG, null, null);
        assertEquals(preview, imports.preview(ADMIN, "spreadsheet", book, "STANDARD", ORG, null, null));
        assertEquals("0.00", JSON.valueToTree(core.summary(USER, date, date)).at("/metrics/totalPoints").asText());
        String importId = truth(preview, "importId");
        var row = JSON.valueToTree(imports.rows(ADMIN, importId, 50, null)).at("/items/0");
        assertEquals("NEW", truth(row, "status"));
        var selection = body("""
                {"expectedVersion":"1","rowIds":["%s"]}
                """.formatted(truth(row, "rowId")));
        var committed = imports.commit(ADMIN, importId, "commit", selection);
        assertEquals(committed, imports.commit(ADMIN, importId, "commit", selection));
        assertEquals("IMPORT", committed.at("/records/0/source").asText());
        assertEquals("1.00", JSON.valueToTree(core.summary(USER, date, date)).at("/metrics/totalPoints").asText());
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
        assertEquals("1.00", JSON.valueToTree(core.summary(USER, date, date)).at("/metrics/totalPoints").asText());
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
        assertEquals("0.50", JSON.valueToTree(core.summary(USER, date, date)).at("/metrics/totalPoints").asText());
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
        when(people.historicalMemberOptions(ORG, ServiceHoursReports.start(periodStart),
                ServiceHoursReports.start(periodEnd.plusDays(1)), ADMIN, "人员", 0, 51))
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
        verify(people, atLeastOnce()).historicalMembers(ORG, ServiceHoursReports.start(periodStart),
                ServiceHoursReports.start(periodEnd.plusDays(1)));
    }

    @Test
    void candidateQueryUsesHistoricalMembershipAndExcludesPriorOperatorBinding() {
        var from = ServiceHoursReports.start(day.minusDays(50));
        var until = from.plusDays(1);
        db.update("INSERT INTO user_profile(id, openid, status) VALUES (?, 'import-scope-actor', 1)", ADMIN);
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
        var session = truth(core.createSession(ADMIN, item, "checkin-session", body("""
                {"title":"签到场次","date":"%s","attendanceRule":{"mode":"CHECK_IN_OUT","startsAt":"%s","endsAt":"%s"}}
                """.formatted(shanghaiDate(starts), ServiceHoursProtocol.wireTime(starts),
                ServiceHoursProtocol.wireTime(now.plusMinutes(5))))), "sessionId");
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
        core.cancelSession(ADMIN, session, "cancel-checkin");
        assertEquals("/problems/service-state-conflict", assertThrows(ContractProblemException.class,
                () -> core.recognize(ADMIN, session, "recognize-cancelled", body("""
                        {"decisions":[{"personId":"person-service","expectedVersion":"3","outcome":"CONFIRM_CANDIDATE"}]}
                        """))).getType());
    }

    @Test
    void totalRoundsOnceAndPartialLegacyPeriodsAreExcluded() {
        LocalDate date = day.minusDays(40);
        var volunteer = new ServiceHoursMapper.Recognition("volunteer", "session", PERSON, "item", "活动", "人员",
                ORG, "VOLUNTEERING", date, date, null, "MANUAL", "EFFECTIVE", 1, 1, "service-hours-r1", store.now());
        var duty = new ServiceHoursMapper.Recognition("duty", "session", PERSON, "item", "值班", "人员",
                ORG, "DUTY_SERVICE", date, date, null, "MANUAL", "EFFECTIVE", 1, 1, "service-hours-r1", store.now());
        var legacy = new ServiceHoursMapper.Recognition("legacy", "session", PERSON, "item", "值班", "人员",
                ORG, "DUTY_SERVICE", date.minusDays(1), date, "1", "IMPORT", "EFFECTIVE", 360, 1,
                "service-hours-r1", store.now());
        var result = ServiceHoursService.metrics(List.of(volunteer, duty, legacy), date, date);
        assertEquals(1, result.excluded());
        assertEquals("0.01", result.metrics().get("volunteeringPoints"));
        assertEquals("0.01", result.metrics().get("dutyPoints"));
        assertEquals("0.01", result.metrics().get("totalPoints"));
    }

    @Test
    void realMvcWritesAnOfflineRecordAndServesItsPersonSummary() throws Exception {
        var mvc = org.springframework.test.web.servlet.setup.MockMvcBuilders
                .standaloneSetup(new ServiceHoursController(core))
                .setMessageConverters(new org.springframework.http.converter.json.MappingJackson2HttpMessageConverter(JSON))
                .setControllerAdvice(new cn.jualn.miniapp.common.exception.GlobalExceptionHandler())
                .build();
        var date = day.minusDays(30);
        var evidence = new ArrayList<Map<String,Object>>();
        String resource = "/v1/admin/points/service-records";
        UserContext.setUserId(ADMIN);
        var creation = mvc.perform(post(resource).header("Idempotency-Key", "mvc-standalone")
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON).content("""
                                {"organizationId":"org-service","personId":"person-service","category":"VOLUNTEERING",
                                 "title":"现场服务","date":"%s","minutes":120,"reason":"核对确认"}
                                """.formatted(date)))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.minutes").value(120)).andReturn();
        evidence.add(responseEvidence(creation));

        UserContext.setUserId(USER);
        var summary = mvc.perform(get("/v1/users/me/points/service-summary").param("from", date.toString())
                        .param("through", date.toString()))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.metrics.totalPoints").value("1.00")).andReturn();
        evidence.add(responseEvidence(summary));
        var historical = mvc.perform(get("/v1/users/me/points/service-records").param("from", date.toString())
                        .param("through", date.toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].personId").value(PERSON)).andReturn();
        evidence.add(responseEvidence(historical));
        java.nio.file.Files.writeString(java.nio.file.Path.of("target/service-hours-http.json"),
                JSON.writeValueAsString(evidence));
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
        return truth(core.createItem(ADMIN, key, body("""
                {"organizationId":"org-service","category":"%s","title":"服务事项"}
                """.formatted(category))), "itemId");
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
