package cn.jualn.miniapp.module.authorization.service.root;

import cn.jualn.miniapp.module.authorization.service.access.RbacAuthorizationReader;
import cn.jualn.miniapp.module.authorization.service.access.RbacAuthorizationReaderFixture;
import cn.jualn.miniapp.module.authorization.service.catalog.RbacCatalog;
import cn.jualn.miniapp.module.authorization.service.FormalAuthorizationCatalogTest;
import cn.jualn.miniapp.module.authorization.service.catalog.UnifiedDutyCatalog;
import cn.jualn.miniapp.module.authorization.service.duty.UnifiedDutyReader;
import cn.jualn.miniapp.module.authorization.service.evidence.RbacEvidenceCodec;

import cn.jualn.miniapp.module.authorization.mapper.RbacMapper;
import cn.jualn.miniapp.module.user.mapper.UserProfileMapper;
import cn.jualn.miniapp.module.user.service.account.UserCurrentLoginAccess;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import javax.sql.DataSource;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** Exclusive disposable instance only. Tests real MySQL DDL, Flyway and runtime catalog verification. */
@org.junit.jupiter.api.condition.EnabledIfSystemProperty(named = "authorization.test.jdbcUrl", matches = ".+")
class AuthorizationV1MigrationTest {
    static final String RUN=UUID.randomUUID().toString().substring(0,8);
    String actual(String schema) {return schema.equals("mysql")?schema:schema+"_"+RUN;}
    String server=Objects.requireNonNull(System.getProperty("authorization.test.jdbcUrl"));
    DataSource source(String schema) { return new DriverManagerDataSource(server+"/"+actual(schema)+"?sslMode=DISABLED&allowPublicKeyRetrieval=true&connectionTimeZone=UTC", System.getenv().getOrDefault("AUTHORIZATION_TEST_DB_USER","root"), System.getenv().getOrDefault("AUTHORIZATION_TEST_DB_PASSWORD","")); }
    JdbcTemplate schema(String name) {
        assertTrue(server.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]+"));
        var admin=new JdbcTemplate(source("mysql"));
        assertEquals(System.getProperty("authorization.test.serverUuid"),admin.queryForObject("SELECT @@server_uuid",String.class));
        assertEquals(0,admin.queryForObject("SELECT COUNT(*) FROM information_schema.schemata WHERE schema_name=?",Integer.class,actual(name)));
        admin.execute("CREATE DATABASE "+actual(name));return new JdbcTemplate(source(name));
    }
    Flyway flyway(String name,String target) {return Flyway.configure().dataSource(source(name)).target(target).load();}
    void root(JdbcTemplate db) {
        db.update("INSERT INTO user_profile(id,openid,status) VALUES(101,'authorization-migration-root',1)");
        db.update("INSERT INTO rbac_authorization_authority VALUES(101,'ASSIGNMENT','authority-version',UTC_TIMESTAMP(6))");
        db.update("INSERT INTO rbac_user_role_assignment(id,user_id,role_code,namespace,scope_type,granted_at,version,grant_change_id) VALUES('00000000-0000-0000-0000-000000000001',101,'ROOT','AUTHORIZATION','GLOBAL',UTC_TIMESTAMP(6),'root-version','00000000-0000-0000-0000-000000000002')");
    }
    List<Map<String,Object>> baseline(JdbcTemplate db) {
        return db.queryForList("SELECT code,CAST(namespaces AS CHAR) namespaces,catalog_digest FROM rbac_permission_definition ORDER BY code");
    }
    void verify(String schema) throws Exception {
        var factory=new SqlSessionFactoryBean();factory.setDataSource(source(schema));
        var configuration=new org.apache.ibatis.session.Configuration();configuration.setMapUnderscoreToCamelCase(true);factory.setConfiguration(configuration);
        factory.setMapperLocations(new ClassPathResource("mapper/RbacMapper.xml"));
        try(var session=Objects.requireNonNull(factory.getObject()).openSession()) {
            var mapper=session.getMapper(RbacMapper.class);var catalog=new RbacCatalog();
            catalog.verify(mapper.permissions(),mapper.roles(),mapper.members());
            FormalAuthorizationCatalogTest.assertPinned(catalog);
        }
    }
    @Test void emptyAndBothHistoricalCatalogStatesConvergeWithoutChangingPersonnel() throws Exception {
        var empty=schema("authorization_v1_empty");flyway("authorization_v1_empty","latest").migrate();verify("authorization_v1_empty");
        for(String kind:List.of("dev","prod")) {
            String name="authorization_v1_"+kind;var db=schema(name);flyway(name,"101").migrate();root(db);
            if(kind.equals("dev")) {db.update("UPDATE rbac_permission_definition SET lifecycle='ENABLED',readiness='READY',grantable=1,unavailable_reason=NULL");db.update("UPDATE rbac_role SET lifecycle='ENABLED',readiness='READY',grantable=1,unavailable_reason=NULL");}
            var user=db.queryForMap("SELECT id,openid,status,created_at FROM user_profile WHERE id=101");
            var assignment=db.queryForMap("SELECT id,user_id,role_code,namespace,granted_at,version,grant_change_id FROM rbac_user_role_assignment");
            flyway(name,"latest").migrate();flyway(name,"latest").validate();verify(name);
            assertEquals(baseline(empty),baseline(db));assertEquals(user,db.queryForMap("SELECT id,openid,status,created_at FROM user_profile WHERE id=101"));
            assertEquals(assignment,db.queryForMap("SELECT id,user_id,role_code,namespace,granted_at,version,grant_change_id FROM rbac_user_role_assignment"));
            assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM rbac_unified_command WHERE operation='migrateAuthorizationV1'",Integer.class));
            assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=? AND ((table_name='user_profile' AND column_name='role') OR (table_name='rbac_role' AND column_name IN ('readiness','grantable','lifecycle')) OR (table_name='rbac_authorization_authority' AND column_name='source'))",Integer.class,actual(name)));
            assertThrows(Exception.class,()->db.update("INSERT INTO rbac_user_role_assignment(id,user_id,role_code,namespace,granted_at,version,grant_change_id) VALUES(UUID(),101,'ROOT','AUTHORIZATION',UTC_TIMESTAMP(6),UUID(),UUID())"));
        }
    }
    @Test void unclassifiedLegacySourceFailsBeforeDestructiveDdl() {
        String name="authorization_v1_reject";var db=schema(name);flyway(name,"101").migrate();root(db);db.update("UPDATE rbac_authorization_authority SET source='LEGACY' WHERE user_id=101");
        assertThrows(Exception.class,()->flyway(name,"latest").migrate());
        assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=? AND table_name='user_profile' AND column_name='role'",Integer.class,actual(name)));
        assertEquals("LEGACY",db.queryForObject("SELECT source FROM rbac_authorization_authority WHERE user_id=101",String.class));
    }
    @Test void rootLifecycleAndDutyExecutionUseRealFactsAndPreserveBounds() throws Exception {
        String name="authorization_v1_execution";var db=schema(name);flyway(name,"latest").migrate();
        for(long user:List.of(201L,202L,203L)) {
            db.update("INSERT INTO user_profile(id,openid,status) VALUES(?,?,1)",user,"authorization-fixture-"+user);
            db.update("INSERT INTO rbac_authorization_authority(user_id,version,updated_at) VALUES(?,UUID(),UTC_TIMESTAMP(6))",user);
        }
        var store=new RbacRootStore(server+"/"+actual(name),source(name),new RbacCatalog());
        var tool=new RbacRootOperations(store);
        var plan=tool.inspect(RbacRootOperations.Action.BOOTSTRAP,"isolated-acceptance",null,201,"fixture-operator","fixture-approval","a".repeat(64));
        tool.dryRun(plan);var receipt=tool.execute(plan);assertEquals(receipt,tool.execute(plan));
        var root=store.mapper.assignments(201).get(0);
        var dataSource = source(name);
        var factory=new SqlSessionFactoryBean();factory.setDataSource(dataSource);
        var config=new org.apache.ibatis.session.Configuration();config.setMapUnderscoreToCamelCase(true);factory.setConfiguration(config);
        factory.setMapperLocations(new ClassPathResource("mapper/UnifiedMapper.xml"),new ClassPathResource("mapper/PersonBusinessMapper.xml"),new ClassPathResource("mapper/PersonMapper.xml"),new ClassPathResource("mapper/UserProfileMapper.xml"));
        var session=new org.mybatis.spring.SqlSessionTemplate(Objects.requireNonNull(factory.getObject()));
        var users = session.getMapper(UserProfileMapper.class);
        var loginAccess = new UserCurrentLoginAccess(users);
        var userWrites = new org.springframework.transaction.support.TransactionTemplate(
                new org.springframework.jdbc.datasource.DataSourceTransactionManager(dataSource));
        userWrites.executeWithoutResult(tx -> {
            loginAccess.require(201L);
            var profile = users.selectProfileForUpdate(201L);
            assertNotNull(profile);
            assertEquals(201L, profile.getId());
            assertEquals(1, profile.getStatus());
        });
        var scopes=new cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes(session.getMapper(cn.jualn.miniapp.module.person.mapper.PersonBusinessMapper.class),null,null,null);
        var unified=new UnifiedDutyReader(session.getMapper(cn.jualn.miniapp.module.authorization.mapper.UnifiedMapper.class),store.mapper,new RbacCatalog(),new UnifiedDutyCatalog(new RbacCatalog()),scopes);
        var reader=new RbacAuthorizationReader(store.mapper,new RbacCatalog());org.springframework.test.util.ReflectionTestUtils.setField(reader,"unified",unified);
        var owner=store.reads.execute(tx->RbacAuthorizationReaderFixture.readCurrent(reader,201,store.mapper.now()));
        assertTrue(owner.canUseAdmin());assertEquals(1,owner.grants().size());
        assertTrue(owner.allows("article:edit","ARTICLE"));assertTrue(owner.allows("home-banner:manage","HOME"));
        assertFalse(owner.allows("comment:dispose","ARTICLE"));assertFalse(owner.allows("learning-task:revoke-participated","LEARNING_TASK"));
        assertTrue(owner.allowsWork("POINTS_POLICY_MANAGE", "POINTS", "points:policy-manage"));
        assertTrue(owner.allowsWork("LEARNING_CREDIT_MANAGE", "LEARNING_TASK", "learning-task:manage-credit"));
        assertTrue(owner.allowsWork("ACTIVITY_ORGANIZATION_MANAGE", "ACTIVITY", "activity:organization-manage"));
        assertTrue(owner.allowsWork("VOLUNTEER_COORDINATE", "POINTS", "points:volunteer-coordinate"));
        assertTrue(owner.allowsWork("PRACTICE_COORDINATE", "POINTS", "points:practice-coordinate"));
        assertTrue(owner.allowsWork("DUTY_COORDINATE", "POINTS", "points:duty-coordinate"));
        assertTrue(owner.allowsWork("POINTS_ASSESSMENT_MANAGE", "POINTS", "points:assessment-manage"));
        assertTrue(owner.allowsWork("POINTS_NOTICE_PUBLISH", "POINTS", "points:notice-publish"));
        assertTrue(owner.allowsWork("POINTS_APPEAL_REVIEW", "POINTS", "points:appeal-review"));
        assertTrue(owner.allowsWork("POINTS_APPEAL_CONFIRM", "POINTS", "points:appeal-confirm"));
        assertFalse(owner.allows("points:appeal-confirm", "ACTIVITY"));
        assertFalse(owner.allows("points:policy-manage", "LEARNING_TASK"));
        assertFalse(owner.allows("points:service-hours-report", "POINTS"));
        assertTrue(owner.ownerCapabilities().stream().allMatch(c->root.getId().equals(c.rootAssignmentId())));
        assertFalse(store.reads.execute(tx->RbacAuthorizationReaderFixture.readCurrent(reader,202,store.mapper.now())).canUseAdmin());
        var at=store.mapper.now();var until=at.plusDays(1);String assignment=UUID.randomUUID().toString(),scopeId=UUID.randomUUID().toString(),change=UUID.randomUUID().toString();
        var selection=new cn.jualn.miniapp.module.authorization.model.UnifiedModels.Selection("USER_ACCOUNT_READ",new cn.jualn.miniapp.module.authorization.model.UnifiedModels.Target("PLATFORM",null,null),cn.jualn.miniapp.module.authorization.support.RbacTime.wire(until),null);
        var json=RbacEvidenceCodec.mapper();
        var scope=new cn.jualn.miniapp.module.person.bo.PersonBusinessScopeBO.Scope(scopeId,202,"USER_ACCOUNT_READ",assignment,null,root.getId(),json.writeValueAsString(selection),"[]",201,at,until,change,null,null,null);
        db.update("INSERT INTO rbac_user_role_assignment(id,user_id,role_code,namespace,granted_at,expires_at,version,grant_change_id) VALUES(?,202,'USER_ACCOUNT_READ_V1','USER',?,?,UUID(),?)",assignment,at,until,change);
        session.getMapper(cn.jualn.miniapp.module.person.mapper.PersonBusinessMapper.class).insertScope(scope);
        db.update("INSERT INTO rbac_unified_command(id,actor,operation,target,command_key,fingerprint,request_json,result_json,audit_json,occurred_at) VALUES(?,201,'commitDutyChange','202',?,?,'{}','{}',?,?)",change,change,"a".repeat(64),json.writeValueAsString(List.of(scope)),at);
        var ordinary=store.reads.execute(tx->RbacAuthorizationReaderFixture.readCurrent(reader,202,store.mapper.now()));
        assertTrue(ordinary.allowsWork("USER_ACCOUNT_READ","USER","user:read"));assertFalse(ordinary.allows("user:manage","USER"));assertTrue(ordinary.ownerCapabilities().isEmpty());
        assertEquals(List.of("USER_ACCOUNT_READ"),cn.jualn.miniapp.module.user.service.management.AccountManagement.from(ordinary).dutyCodes());
        db.update("UPDATE rbac_user_role_assignment SET revoked_at=UTC_TIMESTAMP(6),revoke_change_id=UUID(),version=UUID() WHERE id=?",assignment);
        assertFalse(store.reads.execute(tx->RbacAuthorizationReaderFixture.readCurrent(reader,202,store.mapper.now())).canUseAdmin());
        var transfer=tool.inspect(RbacRootOperations.Action.TRANSFER,"isolated-acceptance",201L,203,"fixture-operator","fixture-approval","b".repeat(64));tool.execute(transfer);
        assertFalse(store.reads.execute(tx->RbacAuthorizationReaderFixture.readCurrent(reader,201,store.mapper.now())).canUseAdmin());
        assertTrue(store.reads.execute(tx->RbacAuthorizationReaderFixture.readCurrent(reader,203,store.mapper.now())).allows("article:edit","ARTICLE"));
        assertThrows(IllegalStateException.class,()->tool.inspect(RbacRootOperations.Action.BOOTSTRAP,"isolated-acceptance",null,201,"fixture-operator","fixture-approval","a".repeat(64)));
    }

    @Test void originalDutyApprovalIsRequiredAndRevokedOrExpiredAppointmentsRemainEnded() throws Exception {
        for(String kind:List.of("approved","unproven","revoked","expired")) {
            String name="authorization_v1_scope_"+kind;var db=schema(name);flyway(name,"101").migrate();root(db);
            db.update("INSERT INTO user_profile(id,openid,status) VALUES(102,?,1)","scope-"+kind);
            db.update("INSERT INTO rbac_authorization_authority VALUES(102,'ASSIGNMENT',UUID(),UTC_TIMESTAMP(6))");
            var at=java.time.LocalDateTime.now(java.time.ZoneOffset.UTC).minusDays(2).withNano(0);var until=kind.equals("expired")?at.plusDays(1):at.plusDays(3);
            String assignment=UUID.randomUUID().toString(),scopeId=UUID.randomUUID().toString(),change=UUID.randomUUID().toString();
            var selected=new cn.jualn.miniapp.module.authorization.model.UnifiedModels.Selection("USER_ACCOUNT_READ",new cn.jualn.miniapp.module.authorization.model.UnifiedModels.Target("PLATFORM",null,null),cn.jualn.miniapp.module.authorization.support.RbacTime.wire(until),null);
            var json=RbacEvidenceCodec.mapper();String selection=json.writeValueAsString(selected);
            var original=new cn.jualn.miniapp.module.person.bo.PersonBusinessScopeBO.Scope(scopeId,102,"USER_ACCOUNT_READ",assignment,null,"00000000-0000-0000-0000-000000000001",selection,"[]",101,at,until,change,null,null,null);
            db.update("INSERT INTO rbac_user_role_assignment(id,user_id,role_code,namespace,scope_type,origin_kind,current_slot,granted_at,expires_at,version,grant_change_id) VALUES(?,102,'USER_ACCOUNT_READ_V1','USER','GLOBAL','UNIFIED',NULL,?,?,UUID(),?)",assignment,at,until,change);
            db.update("INSERT INTO person_business_scope(id,grantee_user_id,duty_code,assignment_id,root_assignment_id,selection,member_bindings,granted_by,granted_at,expires_at,change_id) VALUES(?,102,'USER_ACCOUNT_READ',?,'00000000-0000-0000-0000-000000000001',?,'[]',101,?,?,?)",scopeId,assignment,selection,at,until,change);
            if(kind.equals("approved"))db.update("INSERT INTO rbac_unified_command(id,actor,operation,target,command_key,fingerprint,request_json,result_json,audit_json,occurred_at) VALUES(?,101,'commitDutyChange','102',?,?,'{}','{}',?,?)",change,change,"a".repeat(64),json.writeValueAsString(List.of(original)),at);
            if(kind.equals("revoked")) {
                db.update("UPDATE person_business_scope SET revoked_at=UTC_TIMESTAMP(6),revoked_by=101,revocation_reason='ended fixture' WHERE id=?",scopeId);
                db.update("UPDATE rbac_user_role_assignment SET revoked_at=UTC_TIMESTAMP(6),revoke_change_id=UUID(),current_slot=NULL WHERE id=?",assignment);
            }
            var before=db.queryForMap("SELECT * FROM person_business_scope WHERE id=?",scopeId);
            if(kind.equals("unproven")) {
                assertThrows(Exception.class,()->flyway(name,"latest").migrate());
                assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=? AND table_name='user_profile' AND column_name='role'",Integer.class,actual(name)));
            } else {flyway(name,"latest").migrate();verify(name);}
            assertEquals(before,db.queryForMap("SELECT * FROM person_business_scope WHERE id=?",scopeId));
        }
    }

}
