package cn.jualn.miniapp.module.report.service.casework;

import cn.jualn.miniapp.module.person.api.PersonBusinessScope;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.authorization.mapper.RbacMapper;
import cn.jualn.miniapp.module.authorization.mapper.UnifiedMapper;
import cn.jualn.miniapp.module.authorization.model.UnifiedModels.Selection;
import cn.jualn.miniapp.module.authorization.model.UnifiedModels.Target;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.authorization.service.access.RbacAuthorizationReader;
import cn.jualn.miniapp.module.authorization.service.catalog.RbacCatalog;
import cn.jualn.miniapp.module.authorization.service.catalog.UnifiedDutyCatalog;
import cn.jualn.miniapp.module.authorization.service.duty.UnifiedDutyReader;
import cn.jualn.miniapp.module.authorization.service.evidence.RbacEvidenceCodec;
import cn.jualn.miniapp.module.authorization.service.root.AuthorizationTestRoot;
import cn.jualn.miniapp.module.authorization.support.RbacTime;
import cn.jualn.miniapp.module.content.mapper.GrowthContentMapper;
import cn.jualn.miniapp.module.content.service.target.GrowthManagementTargets;
import cn.jualn.miniapp.module.person.mapper.PersonBusinessMapper;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.post.mapper.GrowthRecordMapper;
import cn.jualn.miniapp.module.post.service.growth.GrowthRecordAccess;
import cn.jualn.miniapp.module.report.mapper.ReportMapper;
import cn.jualn.miniapp.security.AdminContextFixture;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Dedicated MySQL 8.4 only. Real formal catalog, assignment and duty proof readers, case SQL and root links.
 * Synthetic duty evidence and thread-local caller, not an HTTP/login or grant-workflow test.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@EnabledIfSystemProperty(named = "report.scope.test.jdbcUrl",
        matches = "jdbc:mysql://127[.]0[.]0[.]1:[0-9]{1,5}/report_scope_test_[a-z0-9]+")
class ReportCaseScopeDatabaseTest {
    private static final long ROOT = 201, PLATFORM = 202, A = 203, BOTH = 204, MIXED = 205, ENDED = 206, BROKEN = 207;
    private JdbcTemplate db;
    private TransactionTemplate reads;
    private ReportCaseQueries queries;
    private ReportMapper reports;
    private RbacMapper rbac;
    private PersonBusinessMapper scopes;
    private UnifiedDutyCatalog duties;
    private String rootAssignment;

    @BeforeAll
    void setUp() throws Exception {
        String url = System.getProperty("report.scope.test.jdbcUrl");
        var source = new DriverManagerDataSource(
                url + "?sslMode=DISABLED&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai", "root", "");
        var properties = new Properties();
        properties.setProperty("sessionVariables", "time_zone='+08:00'");
        source.setConnectionProperties(properties);
        db = new JdbcTemplate(source);
        assertEquals(System.getProperty("report.scope.test.serverUuid"), db.queryForObject("SELECT @@server_uuid", String.class));
        assertTrue(db.queryForObject("SELECT VERSION()", String.class).startsWith("8.4."));
        assertEquals("+08:00", db.queryForObject("SELECT @@session.time_zone", String.class));
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE()", Integer.class));
        Flyway.configure().dataSource(source).load().migrate();
        for (long id = ROOT; id <= BROKEN; id++) {
            db.update("INSERT INTO user_profile(id,openid,nickname,status) VALUES(?,?,?,1)", id, "scope-" + id, "author-" + id);
        }
        AuthorizationTestRoot.initializeSubjects(db);
        AuthorizationTestRoot.bootstrap(url, source, ROOT);

        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(source);
        var configuration = new MybatisConfiguration();
        configuration.setMapUnderscoreToCamelCase(true);
        configuration.addMapper(GrowthRecordMapper.class);
        factory.setConfiguration(configuration);
        factory.setMapperLocations(new ClassPathResource("mapper/RbacMapper.xml"),
                new ClassPathResource("mapper/UnifiedMapper.xml"), new ClassPathResource("mapper/PersonBusinessMapper.xml"),
                new ClassPathResource("mapper/ReportMapper.xml"), new ClassPathResource("mapper/GrowthContentMapper.xml"));
        var session = new SqlSessionTemplate(factory.getObject());
        rbac = session.getMapper(RbacMapper.class);
        scopes = session.getMapper(PersonBusinessMapper.class);
        reports = session.getMapper(ReportMapper.class);
        var catalog = new RbacCatalog();
        duties = new UnifiedDutyCatalog(catalog);
        var reader = new RbacAuthorizationReader(rbac, catalog);
        var unified = new UnifiedDutyReader(session.getMapper(UnifiedMapper.class), rbac, catalog, duties,
                new PersonBusinessScopes(scopes, null, null, null));
        ReflectionTestUtils.setField(reader, "unified", unified);
        var auth = new CurrentAuthorization(reader);
        var growth = new GrowthRecordAccess(session.getMapper(GrowthRecordMapper.class), null, null, auth, null);
        queries = new ReportCaseQueries(auth, new GrowthManagementTargets(session.getMapper(GrowthContentMapper.class), growth),
                growth, reports, null, null);
        reads = new TransactionTemplate(new DataSourceTransactionManager(source));
        reads.setReadOnly(true);
        rootAssignment = rbac.assignments(ROOT).get(0).getId();
        grant(PLATFORM, "REPORT_HANDLE", null);
        grant(A, "REPORT_READ", "org-A");
        grant(BOTH, "REPORT_READ", "org-A");
        grant(BOTH, "REPORT_RESOLVE", "org-B");
        grant(MIXED, "REPORT_READ", null);
        grant(MIXED, "REPORT_HANDLE", "org-A");
        grant(ENDED, "REPORT_READ", "org-A");
        grant(ENDED, "REPORT_READ", "org-B");
        grant(BROKEN, "REPORT_READ", "org-A");
        seedReports();
    }

    private void grant(long actor, String duty, String org) throws Exception {
        // Same immutable duty evidence shape as AuthorizationV1MigrationTest; no catalog changes.
        var assignment = UUID.randomUUID().toString();
        var change = UUID.randomUUID().toString();
        var now = rbac.now();
        var until = actor == ENDED && "org-A".equals(org) ? now.minusHours(1) : now.plusDays(1);
        var at = until.isBefore(now) ? until.minusHours(1) : now;
        var target = new Target(org == null ? "PLATFORM" : "ORGANIZATION", null, org);
        var selection = new Selection(duty, target, RbacTime.wire(until), null);
        var json = RbacEvidenceCodec.mapper();
        var scope = new PersonBusinessScope(UUID.randomUUID().toString(), actor, duty, assignment, null, rootAssignment,
                json.writeValueAsString(selection), "[]", ROOT, at, until, change, null, null, null);
        db.update("""
                INSERT INTO rbac_user_role_assignment(id,user_id,role_code,namespace,granted_at,expires_at,version,grant_change_id)
                VALUES(?,?,?,'REPORT',?,?,UUID(),?)
                """, assignment, actor, duties.template(duty).roleCode(), at, until, change);
        scopes.insertScope(scope);
        if (actor != BROKEN) {
            db.update("""
                    INSERT INTO rbac_unified_command(id,actor,operation,target,command_key,fingerprint,
                                                     request_json,result_json,audit_json,occurred_at)
                    VALUES(?,?,'commitDutyChange',?,?,?,'{}','{}',?,?)
                    """, change, ROOT, Long.toString(actor), change, "a".repeat(64), json.writeValueAsString(List.of(scope)), at);
        }
    }

    private void seedReports() {
        db.update("""
                INSERT INTO post(id,user_id,content,status,audit_status) VALUES
                (101,201,'ordinary',2,1),(102,201,'growth A',2,1),(103,201,'growth B',2,1),(104,201,'birthday A',2,1)
                """);
        db.update("""
                INSERT INTO post_growth_record(post_id,person_id,organization_id,record_type) VALUES
                (102,'owner','org-A','GROWTH'),(103,'owner','org-B','GROWTH'),(104,'owner','org-A','POLITICAL_BIRTHDAY')
                """);
        db.update("""
                INSERT INTO comment(id,user_id,target_type,target_id,content) VALUES
                (101,202,1,101,'ordinary comment'),(102,202,1,102,'A reply'),(103,202,1,103,'B reply')
                """);
        // A soft-deleted comment keeps the original scope. A physically missing one cannot be assigned to PLATFORM.
        db.update("UPDATE comment SET deleted_at=NOW() WHERE id=102");
        db.update("""
                INSERT INTO report(reporter_id,target_type,target_id,reason,status,created_at,handled_at) VALUES
                (201,1,101,1,0,CURRENT_DATE,NULL),
                (201,4,101,1,1,CURRENT_DATE - INTERVAL 1 DAY,CURRENT_DATE),
                (202,1,102,1,1,CURRENT_DATE - INTERVAL 1 DAY,CURRENT_DATE - INTERVAL 1 DAY),
                (203,1,102,1,1,CURRENT_DATE - INTERVAL 1 DAY,CURRENT_DATE),
                (204,1,102,2,1,CURRENT_DATE,CURRENT_DATE),
                (205,1,102,5,0,CURRENT_DATE,NULL),
                (203,4,102,1,1,CURRENT_DATE - INTERVAL 1 DAY,CURRENT_DATE),
                (204,4,102,1,1,CURRENT_DATE - INTERVAL 1 DAY,CURRENT_DATE),
                (204,1,103,1,0,CURRENT_DATE - INTERVAL 1 DAY,NULL),
                (204,4,103,1,0,CURRENT_DATE,NULL),
                (204,1,104,1,0,CURRENT_DATE,NULL),
                (204,4,999,1,0,CURRENT_DATE,NULL),
                (204,6,202,1,0,CURRENT_DATE,NULL)
                """);
    }

    @Test
    void platformAndGrowthAreIndependentEvenForCombinedDutiesAndRoot() {
        for (long actor : List.of(PLATFORM, MIXED, ROOT)) {
            check(page(actor, null, null), 1, 0, 1, 1, "comment:101", "post:101");
            check(page(actor, "NONE", null), 1, 0, 1, 1, "comment:101", "post:101");
        }
        denied(PLATFORM, "ALL", null, 404);
        denied(A, null, null, 403);
        for (long actor : List.of(A, MIXED)) {
            check(page(actor, "ALL", null), 2, 1, 3, 2, "post:104", "comment:102", "post:102");
            check(page(actor, "POLITICAL_BIRTHDAY", null), 1, 0, 1, 0, "post:104");
            denied(actor, "ALL", "org-B", 404);
        }
        for (long actor : List.of(BOTH, ROOT)) {
            check(page(actor, "ALL", null), 4, 1, 4, 2, "post:104", "comment:103", "post:103", "comment:102", "post:102");
            check(page(actor, "GROWTH", "org-A"), 1, 1, 2, 2, "comment:102", "post:102");
            check(page(actor, "ALL", "org-B"), 2, 0, 1, 0, "comment:103", "post:103");
            check(page(actor, "POLITICAL_BIRTHDAY", "org-B"), 0, 0, 0, 0);
        }
        var linked = page(A, "GROWTH", null).getItems();
        assertEquals("org-A", linked.get(0).getGrowthRecord().organizationId());
        assertEquals(102L, linked.get(0).getGrowthRecord().postId());
        assertEquals(4L, linked.get(1).getReportCount());
    }

    @Test
    void listFiltersAndCursorDoNotReduceTheAuthorizedOverview() {
        var query = ReportCaseQuery.builder().growthType("GROWTH").growthOrganizationId("org-A")
                .pageSize(1).build();
        var first = read(BOTH, query);
        check(first, 1, 1, 2, 2, "comment:102");
        assertTrue(first.getHasMore());
        query.setCursor(first.getNextCursor());
        check(read(BOTH, query), 1, 1, 2, 2, "post:102");
        query.setGrowthOrganizationId("org-B");
        assertEquals(400, assertThrows(ContractProblemException.class, () -> read(BOTH, query)).getStatus().value());
        check(read(BOTH, ReportCaseQuery.builder().growthType("ALL").growthOrganizationId("org-A")
                .keyword("missing-keyword").targetType("comment").reason("porn").status("pending").build()),
                2, 1, 3, 2);
    }

    @Test
    void expiredAndRevokedAssignmentsCannotBeReusedAndMissingProofIsNotZero() {
        check(page(ENDED, "ALL", null), 2, 0, 1, 0, "comment:103", "post:103");
        assertEquals(1, db.update("""
                UPDATE rbac_user_role_assignment SET revoked_at=UTC_TIMESTAMP(6),revoke_change_id=UUID(),version=UUID()
                WHERE user_id=? AND expires_at>UTC_TIMESTAMP(6)
                """, ENDED));
        denied(ENDED, "ALL", null, 404);
        denied(BROKEN, "ALL", null, 503);
        denied(A, "ALL", "org-a", 404);
        denied(A, null, "org-A", 400);
        assertEquals(0L, reports.selectGrowthCaseSummary("ALL", null, List.of("org-a")).getReportsToday());
        assertTrue(reports.selectGrowthCasePage(null, null, null, null, null, 20, "ALL", null, List.of()).isEmpty());
    }

    private ReportCasePage page(long actor, String type, String org) {
        return read(actor, ReportCaseQuery.builder().growthType(type).growthOrganizationId(org).build());
    }

    private ReportCasePage read(long actor, ReportCaseQuery query) {
        AdminContextFixture.open(actor);
        try {
            return reads.execute(tx -> queries.pageCases(query));
        } finally {
            AdminContextFixture.close();
        }
    }

    private void denied(long actor, String type, String org, int status) {
        var problem = assertThrows(ContractProblemException.class, () -> page(actor, type, org));
        assertEquals(status, problem.getStatus().value());
        if (status == 404) assertEquals("/problems/not-found", problem.getType());
    }

    private static void check(ReportCasePage page, long pending, long urgent, long today, long handled, String... keys) {
        assertEquals(List.of(keys), page.getItems().stream().map(i -> i.getTargetType() + ":" + i.getTargetId()).toList());
        assertEquals(pending, page.getSummary().getPendingCases());
        assertEquals(urgent, page.getSummary().getUrgentCases());
        assertEquals(today, page.getSummary().getReportsToday());
        assertEquals(handled, page.getSummary().getCompletedToday());
    }
}
