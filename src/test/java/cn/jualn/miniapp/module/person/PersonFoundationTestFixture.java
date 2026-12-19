package cn.jualn.miniapp.module.person;

import cn.jualn.miniapp.module.person.model.LocalMembership.LocalMemberChange;
import cn.jualn.miniapp.module.person.model.LocalMembership.LocalMemberKind;
import cn.jualn.miniapp.module.person.model.PersonIdentity.ChangeKind;
import cn.jualn.miniapp.module.person.model.PersonIdentity.IdentityChange;
import cn.jualn.miniapp.module.person.model.PersonMemberships.MemberInput;
import cn.jualn.miniapp.module.person.model.PersonMemberships.MembershipChange;
import cn.jualn.miniapp.module.person.model.PersonScopeGrant;
import cn.jualn.miniapp.module.person.model.PersonScopeGrant.Action;
import cn.jualn.miniapp.module.person.model.PersonScopeGrant.ActionSet;
import cn.jualn.miniapp.module.person.model.PersonScopeGrant.Domain;
import cn.jualn.miniapp.module.person.model.PersonScopeGrant.Reason;
import cn.jualn.miniapp.module.person.model.PersonScopeGrant.Target;
import cn.jualn.miniapp.module.person.model.Verification;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import org.springframework.http.HttpStatus;
import cn.jualn.miniapp.module.authorization.service.access.RbacAuthorizationReader;
import cn.jualn.miniapp.module.authorization.service.catalog.RbacCatalog;
import cn.jualn.miniapp.module.authorization.web.RbacExceptionHandler;
import cn.jualn.miniapp.module.authorization.mapper.RbacMapper;
import cn.jualn.miniapp.module.authorization.support.RbacTime;
import cn.jualn.miniapp.module.authorization.service.access.TransactionalAuthorization;
import cn.jualn.miniapp.module.authorization.web.UnifiedAuthorizationController;
import cn.jualn.miniapp.module.authorization.service.governance.UnifiedAuthorizationService;
import cn.jualn.miniapp.module.authorization.service.governance.UnifiedAuthorizationQueries;
import cn.jualn.miniapp.module.person.service.access.DutyCandidateDirectory;
import cn.jualn.miniapp.module.authorization.service.catalog.UnifiedDutyCatalog;
import cn.jualn.miniapp.module.authorization.service.duty.UnifiedDutyReader;
import cn.jualn.miniapp.module.authorization.mapper.UnifiedMapper;
import cn.jualn.miniapp.module.authorization.model.UnifiedModels;

import cn.jualn.miniapp.module.person.service.facts.PersonFactReaders;
import cn.jualn.miniapp.module.person.service.facts.PersonCatalog;
import cn.jualn.miniapp.module.person.service.access.PersonAuthentication;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.person.service.access.PersonAuthorityGate;
import cn.jualn.miniapp.module.person.service.profile.ManagedPersonService;
import cn.jualn.miniapp.module.person.service.profile.ManagedPersonIdentifierService;
import cn.jualn.miniapp.module.person.service.profile.ManagedPersonAccess;
import cn.jualn.miniapp.module.person.service.profile.PersonIdentifierNamespaces;
import cn.jualn.miniapp.module.person.service.binding.ManagedPersonBindingService;
import cn.jualn.miniapp.module.person.service.binding.PersonBindingTransitions;
import cn.jualn.miniapp.module.person.service.roster.PartyCohorts;
import cn.jualn.miniapp.module.person.service.roster.PartyRosterImports;
import cn.jualn.miniapp.module.person.service.roster.RosterAccess;
import cn.jualn.miniapp.module.person.service.roster.RosterUploadService;
import cn.jualn.miniapp.module.person.service.roster.RosterUploadCommands;
import cn.jualn.miniapp.module.person.service.roster.RosterWorkbook;
import cn.jualn.miniapp.module.person.service.roster.RosterApplicationThrottle;
import cn.jualn.miniapp.module.person.service.qualification.MentorManagementService;
import cn.jualn.miniapp.module.person.service.qualification.PersistentMentorQualification;
import cn.jualn.miniapp.module.person.service.support.ManagedPersonJournal;
import cn.jualn.miniapp.module.person.service.support.PersonnelJournal;
import cn.jualn.miniapp.module.person.service.support.PersonPrivateData;

import cn.jualn.miniapp.common.exception.*;
import cn.jualn.miniapp.config.JacksonConfig;
import cn.jualn.miniapp.module.person.service.facts.ChangePersonOrganization;
import cn.jualn.miniapp.module.person.web.PersonNoStoreFilter;
import cn.jualn.miniapp.module.person.web.PersonProblemAdvice;
import cn.jualn.miniapp.module.person.web.profile.ManagedPersonController;
import cn.jualn.miniapp.module.person.web.qualification.MentorQualificationController;
import cn.jualn.miniapp.module.person.web.identity.PartyIdentityController;
import cn.jualn.miniapp.module.person.web.roster.PartyRosterController;
import cn.jualn.miniapp.module.person.web.qualification.QualificationProblemAdvice;
import cn.jualn.miniapp.module.person.mapper.PersonMapper;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.fasterxml.jackson.databind.*;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import javax.sql.DataSource;
import org.apache.ibatis.session.SqlSessionFactory;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.request.*;
import static org.junit.jupiter.api.Assertions.*;

/** Real MySQL, proxies and loopback HTTP. Session/capability fixture is EXPLICIT TEST DOUBLE.
 * TestCatalog can approve synthetic stages solely to exercise generic lifecycle storage. */
@EnabledIfSystemProperty(named="person.test.jdbcUrl",matches="jdbc:mysql://127[.]0[.]0[.]1:[0-9]+/person_foundation_test_[a-z0-9]+")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PersonFoundationTestFixture {
    cn.jualn.miniapp.module.person.service.facts.PersonOrganizations organizationFacts() { return context.getBean(cn.jualn.miniapp.module.person.service.facts.PersonOrganizations.class); }

    cn.jualn.miniapp.module.person.service.binding.PartyIdentityClaims identityClaims() { return context.getBean(cn.jualn.miniapp.module.person.service.binding.PartyIdentityClaims.class); }

    ConfigurableApplicationContext context;
    JdbcTemplate db;
    PersonFactReaders readers;
    PersonMapper mapper;
    TestAuthentication auth;
    TestCatalog catalog;
    TransactionTemplate tx;
    ObjectMapper json=new ObjectMapper().findAndRegisterModules().disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    List<Map<String,Object>> httpEvidence=new ArrayList<>();
    List<Map<String,Object>> readerEvidence=new ArrayList<>();
    String url,base;
    long sequence=1000;
    static DataSource source(String url) { return new DriverManagerDataSource(url+"?sslMode=DISABLED&allowPublicKeyRetrieval=true&connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true",System.getenv().getOrDefault("MANAGED_PERSON_TEST_DB_USER","root"),System.getenv().getOrDefault("MANAGED_PERSON_TEST_DB_PASSWORD","")); }
    @BeforeAll void start() throws Exception {
        System.setProperty("people-qualification.encryption-key",Base64.getEncoder().encodeToString(new byte[32]));
        var matching=new byte[32];Arrays.fill(matching,(byte)1);System.setProperty("people-qualification.match-key",Base64.getEncoder().encodeToString(matching));
        System.setProperty("people-qualification.student-number-namespace","SYNTHETIC_CAMPUS");System.setProperty("people-qualification.student-number-display-name","Synthetic test namespace");
        url=System.getProperty("person.test.jdbcUrl");String name=url.substring(url.lastIndexOf('/')+1),upgrade=name.replace("_test_","_upgrade_");
        var admin=new JdbcTemplate(source(url.substring(0,url.lastIndexOf('/'))+"/mysql"));
        admin.execute("CREATE DATABASE "+name);admin.execute("CREATE DATABASE "+upgrade);
        var fresh=Flyway.configure().dataSource(source(url)).load();fresh.migrate();fresh.validate();
        context=SpringApplication.run(Config.class,"--spring.profiles.active=dev","--spring.datasource.url="+url,"--server.address=127.0.0.1","--server.port=0","--spring.config.location=optional:classpath:/person-no-config.yml","--spring.main.banner-mode=off","--logging.level.root=WARN");
        db=context.getBean(JdbcTemplate.class);readers=context.getBean(PersonFactReaders.class);mapper=context.getBean(PersonMapper.class);auth=context.getBean(TestAuthentication.class);catalog=context.getBean(TestCatalog.class);
        tx=new TransactionTemplate(context.getBean(DataSourceTransactionManager.class));tx.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);tx.setTimeout(10);
        base="http://127.0.0.1:"+((ServletWebServerApplicationContext)context).getWebServer().getPort();
        for(long id:new long[]{1,2,3,9,10}) addUser(id);
        cn.jualn.miniapp.module.authorization.service.root.AuthorizationTestRoot.bootstrap(url,source(url),1);

    }
    @AfterAll void stop() throws Exception {
        if(context!=null) context.close();Files.createDirectories(Path.of("target/person-foundation"));json.writerWithDefaultPrettyPrinter().writeValue(Path.of("target/person-foundation/http.json").toFile(),httpEvidence);
        json.writerWithDefaultPrettyPrinter().writeValue(Path.of("target/person-foundation/readers.json").toFile(),readerEvidence);
    }
    @BeforeEach void reset() { auth.denied.clear();auth.onRequire=null;catalog.confirmed=false; }
    long unifiedUser() {return user();}
    void enableUnifiedPerson() {}
    String unifiedExpiry() {return RbacTime.wire(LocalDateTime.now(ZoneOffset.UTC).plusDays(1).withNano(0));}
    cn.jualn.miniapp.module.authorization.model.UnifiedModels.Selection unifiedSelection(String organization) {
        return new cn.jualn.miniapp.module.authorization.model.UnifiedModels.Selection("ORG_MEMBER_MAINTAIN",new cn.jualn.miniapp.module.authorization.model.UnifiedModels.Target("ORGANIZATION",null,organization),unifiedExpiry(),null);
    }

    final List<String> localTestScopes=new ArrayList<>();
    void localTestGrant(String organization) throws Exception { localTestScopes.add(orgGrant(9,organization,Domain.ORGANIZATION,Action.READ,Action.MAINTAIN).scopeGrantId()); }
    @AfterEach void retireLocalTestScopes() {
        for(var id:localTestScopes) context.getBean(cn.jualn.miniapp.module.person.service.facts.PersonScopeGovernance.class).revoke(1,id,new Reason("local fixture complete","isolated-test"),key(),context.getBean(cn.jualn.miniapp.module.person.service.facts.PersonScopeGovernance.class).scope(1,id).etag());
        localTestScopes.clear();
    }
    LocalMemberChange localChange(LocalMemberKind kind) { return new LocalMemberChange(kind,"verified local fact","MANUAL_CONFIRMATION_NO_MATERIAL"); }

    long user() { long id=sequence++;addUser(id);subject(id);return id; }
    String subject(String person) { return person; }
    String subject(long user) {
        var persons=context.getBean(cn.jualn.miniapp.module.person.mapper.ManagedPersonMapper.class);
        var binding=persons.accountBinding(user);if(binding!=null) return binding.getPersonId();
        var profiles=context.getBean(ManagedPersonService.class);var links=context.getBean(ManagedPersonBindingService.class);
        var profile=profiles.createManagedPerson(1,new cn.jualn.miniapp.module.person.model.PersonProfiles.Create("Synthetic person "+user,null,"explicit fixture","synthetic source"),key());
        if(user==1) {
            String id=key();db.update("INSERT INTO person_account_binding(id,user_id,person_id,status,revision,started_at,verification_method,source_reference,started_by) VALUES(?,1,?,'ACTIVE',1,UTC_TIMESTAMP(6),'ADMIN_MANUAL','explicit synthetic self-governance fixture',2)",id,profile.value().personId());
            db.update("UPDATE person_profile SET binding_revision=binding_revision+1 WHERE id=?",profile.value().personId());db.update("INSERT INTO person_account_binding_slot(user_id,revision) VALUES(1,1)");
        } else {
            var personSlot=links.getPersonAccountBinding(1,profile.value().personId()).value().version();var accountSlot=links.getAccountPersonBinding(1,user).value().version();
            links.createUserPersonBinding(1,new cn.jualn.miniapp.module.person.model.PersonBindings.Bind(profile.value().personId(),Long.toString(user),profile.value().version(),personSlot,accountSlot,"explicit fixture","synthetic source"),key());
        }
        return profile.value().personId();
    }
    void addUser(long id) { db.update("INSERT INTO user_profile(id,openid) VALUES(?,?)",id,"person-test-"+id);db.update("INSERT INTO rbac_authorization_authority(user_id,version,updated_at) VALUES(?,?,UTC_TIMESTAMP(6))",id,key()); }
    String key() { return UUID.randomUUID().toString(); }
    IdentityChange identity(ChangeKind kind) { return new IdentityChange(kind,null,null,null,"verified case","case-reference"); }
    MembershipChange members(String... ids) { return new MembershipChange(Verification.VERIFIED,Arrays.stream(ids).map(id->new MemberInput(id,null)).toList(),"verified whole set","case-reference"); }
    PersonScopeGrant grant(long actor,long target,Domain domain,Action... actions) throws Exception {
        return formalGrant(actor,new Target("PERSON",subject(target),null),domain,actions);
    }
    String org() throws Exception {
        return organizationFacts().createOrganization(1,new ChangePersonOrganization("same allowed name","",null,"directory case","case-ref","PARTY_BRANCH"),key()).value().organizationId();
    }
    PersonScopeGrant orgGrant(long actor,String org,Domain domain,Action... actions) throws Exception {
        return formalGrant(actor,new Target("ORGANIZATION",null,org),domain,actions);
    }
    PersonScopeGrant formalGrant(long actor,Target target,Domain domain,Action... actions) throws Exception {
        String duty=domain==Domain.IDENTITY?(Arrays.asList(actions).contains(Action.MAINTAIN)?"PERSON_IDENTITY_MAINTAIN":"PERSON_IDENTITY_READ")
                : domain==Domain.POINTS?"POINTS_PERSON_LEDGER":"PERSON_ORGANIZATION_READ";
        var reader=context.getBean(RbacAuthorizationReader.class);var root=reader.read(1).grants().stream().filter(g->"ROOT".equals(g.roleCode())).findFirst().orElseThrow().assignmentId();
        var selected=new cn.jualn.miniapp.module.authorization.model.UnifiedModels.Selection(duty,new cn.jualn.miniapp.module.authorization.model.UnifiedModels.Target(target.type(),target.personId(),target.organizationId()),unifiedExpiry(),null);
        var intent=new cn.jualn.miniapp.module.authorization.model.UnifiedModels.Intent("GRANT",Long.toString(actor),List.of(selected),root,null,null,"explicit fixture duty");
        var writer=context.getBean(UnifiedAuthorizationService.class);var preview=writer.preview(1,intent,key());var result=writer.commit(1,new cn.jualn.miniapp.module.authorization.model.UnifiedModels.Commit(preview.previewId(),intent),key());
        return new PersonScopeGrant(result.changeId(),Long.toString(actor),"OPERATE",target,new ActionSet(domain,List.of(actions)),"ACTIVE",LocalDateTime.now(ZoneOffset.UTC),LocalDateTime.now(ZoneOffset.UTC).plusDays(1),"1","fixture","fixture","ROOT_OWNER",null,"1",null,null,null);
    }
    void problem(String type,Runnable runnable) { assertEquals("/problems/"+type,assertThrows(ContractProblemException.class,runnable::run).getType()); }
    long count(String table) { return db.queryForObject("SELECT COUNT(*) FROM "+table,Long.class); }

    void evidence(String schema,Object value) { readerEvidence.add(Map.of("schema",schema,"body",json.valueToTree(value))); }

    record Wire(JsonNode body,String etag) {}
    Wire http(String method,String path,Number actor,String body,String key,String match,int status,String schema) throws Exception {
        var req=HttpRequest.newBuilder(URI.create(base+path)).timeout(Duration.ofSeconds(10)).header("Content-Type","application/json");if(actor!=null) req.header("X-Person-Test-Actor",actor.toString());if(key!=null) req.header("Idempotency-Key",key);if(match!=null) req.header("If-Match",match);
        var r=HttpClient.newHttpClient().send(req.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(body)).build(),HttpResponse.BodyHandlers.ofString());
        assertEquals(status,r.statusCode(),r.body());assertEquals("no-store",r.headers().firstValue("Cache-Control").orElse(null));
        var node=json.readTree(r.body());var evidence=new LinkedHashMap<String,Object>();evidence.put("method",method);evidence.put("path",path);evidence.put("status",status);evidence.put("schema",schema);evidence.put("body",node);evidence.put("etag",r.headers().firstValue("ETag").orElse(null));evidence.put("location",r.headers().firstValue("Location").orElse(null));evidence.put("cacheControl",r.headers().firstValue("Cache-Control").orElse(null));evidence.put("contentType",r.headers().firstValue("Content-Type").orElse(null));httpEvidence.add(evidence);
        return new Wire(node,r.headers().firstValue("ETag").orElse(null));
    }
    List<Object> race(Callable<?> a,Callable<?> b) throws Exception {
        var pool=Executors.newFixedThreadPool(2);var start=new CountDownLatch(1);
        try { Callable<Object> one=()->{start.await();try{return a.call();}catch(Exception e){return e;}};Callable<Object> two=()->{start.await();try{return b.call();}catch(Exception e){return e;}};var x=pool.submit(one);var y=pool.submit(two);start.countDown();return List.of(x.get(10,TimeUnit.SECONDS),y.get(10,TimeUnit.SECONDS)); }
        finally { pool.shutdownNow(); }
    }
    static class TestCatalog extends PersonCatalog { volatile boolean confirmed;@Override public boolean confirmed(String stage) { return confirmed; } }
    static class TestAuthentication implements PersonAuthentication {
        Set<String> denied=ConcurrentHashMap.newKeySet();volatile Runnable onRequire;
        @Override public void verifyActor(long actor) { /* Explicit synthetic service-call identity adapter. */ }
        public long actor() {
            var request=RequestContextHolder.getRequestAttributes();if(request instanceof ServletRequestAttributes r) {
                var value=r.getRequest().getHeader("X-Person-Test-Actor");if(value==null) throw new ContractProblemException(org.springframework.http.HttpStatus.UNAUTHORIZED,"/problems/unauthorized","Synthetic session missing");return Long.parseLong(value);
            }return 9;
        }
        public void require(long actor,String namespace,String permission,LocalDateTime at) { if(denied.contains(permission)) throw PersonProblems.denied();if(onRequire!=null) onRequire.run(); }
    }
    @Configuration @EnableAutoConfiguration @EnableTransactionManagement
    @MapperScan(basePackageClasses={PersonMapper.class,RbacMapper.class})
    @Import({cn.jualn.miniapp.module.person.web.roster.PartyPersonnelController.class,PartyCohorts.class,cn.jualn.miniapp.module.person.service.roster.PartyPersonnelDirectory.class,cn.jualn.miniapp.module.person.service.roster.PartyPersonnelPlans.class,cn.jualn.miniapp.module.person.service.qualification.MentorOperationAccess.class,cn.jualn.miniapp.module.person.service.qualification.MentorWorkflowService.class,cn.jualn.miniapp.module.person.service.binding.PersonBindingTransitions.class,cn.jualn.miniapp.module.person.service.access.PersonAuthorityGate.class,cn.jualn.miniapp.module.admin.operation.AdminAuditTestConfiguration.class,ManagedPersonService.class,ManagedPersonIdentifierService.class,ManagedPersonBindingService.class,ManagedPersonAccess.class,ManagedPersonJournal.class,PersonIdentifierNamespaces.class,ManagedPersonController.class,PartyRosterImports.class,cn.jualn.miniapp.module.person.service.roster.PartyRosterEntries.class,cn.jualn.miniapp.module.person.service.roster.PartyRosterImportQueries.class,RosterAccess.class,RosterWorkbook.class,PersistentMentorQualification.class,MentorManagementService.class,
            RosterUploadService.class,RosterUploadCommands.class,
            MentorQualificationController.class,PartyIdentityController.class,PartyRosterController.class,QualificationProblemAdvice.class,
            PersonnelJournal.class,PersonPrivateData.class,cn.jualn.miniapp.module.person.service.facts.PersonFactAccess.class,cn.jualn.miniapp.module.person.service.facts.PersonFactDirectory.class,cn.jualn.miniapp.module.person.service.facts.PersonFactHeads.class,cn.jualn.miniapp.module.person.service.facts.PersonIdentityFacts.class,cn.jualn.miniapp.module.person.service.facts.PersonMembershipFacts.class,cn.jualn.miniapp.module.person.service.facts.PersonScopeGovernance.class,cn.jualn.miniapp.module.person.service.facts.RosterCompletenessGovernance.class,cn.jualn.miniapp.module.person.service.facts.RosterPersonFacts.class,cn.jualn.miniapp.module.person.service.facts.PersonOrganizations.class,cn.jualn.miniapp.module.person.service.binding.PartyIdentityClaims.class,cn.jualn.miniapp.module.person.service.facts.PersonFactJournal.class,PersonFactReaders.class,TransactionalAuthorization.class,RbacAuthorizationReader.class,RbacCatalog.class,cn.jualn.miniapp.module.authorization.service.access.DutyCapabilityQueries.class,cn.jualn.miniapp.module.person.web.identity.PersonIdentityController.class, cn.jualn.miniapp.module.person.web.membership.PersonMembershipController.class, cn.jualn.miniapp.module.person.web.roster.RosterCompletenessController.class, cn.jualn.miniapp.module.person.web.organization.PersonOrganizationsController.class, cn.jualn.miniapp.module.person.web.profile.PersonDirectoryController.class, cn.jualn.miniapp.module.person.web.access.PersonScopesController.class,PersonProblemAdvice.class,PersonNoStoreFilter.class,GlobalExceptionHandler.class,JacksonConfig.class,
            PersonBusinessScopes.class,UnifiedDutyCatalog.class,UnifiedDutyReader.class,UnifiedAuthorizationService.class,UnifiedAuthorizationQueries.class,DutyCandidateDirectory.class,UnifiedAuthorizationController.class,RbacExceptionHandler.class})
    @org.springframework.context.annotation.ComponentScan(basePackages="cn.jualn.miniapp.module.person.service.roster",useDefaultFilters=false,
            includeFilters=@org.springframework.context.annotation.ComponentScan.Filter(type=org.springframework.context.annotation.FilterType.REGEX,pattern=".*(PartyPersonnelCorrections|PartyPersonnelMatching|RosterWorkbookPlan)"))
    static class Config {
        @Bean cn.jualn.miniapp.module.user.service.account.UserAccountService qualificationUsers() {return org.mockito.Mockito.mock(cn.jualn.miniapp.module.user.service.account.UserAccountService.class);}
        @Bean RosterApplicationThrottle qualificationThrottle() {return org.mockito.Mockito.mock(RosterApplicationThrottle.class);}
        @Bean DataSource dataSource() { return source(System.getProperty("person.test.jdbcUrl")); }
        @Bean JdbcTemplate jdbc(DataSource source) { return new JdbcTemplate(source); }
        @Bean DataSourceTransactionManager transactionManager(DataSource source) { return new DataSourceTransactionManager(source); }
        @Bean TestAuthentication authentication() { return new TestAuthentication(); }
        @Bean TestCatalog catalog() { return new TestCatalog(); }
        @Bean cn.jualn.miniapp.module.admin.auth.service.AdminTokenService tokens(TestAuthentication authentication) {
            var tokens=org.mockito.Mockito.mock(cn.jualn.miniapp.module.admin.auth.service.AdminTokenService.class);
            org.mockito.Mockito.when(tokens.requireAuthenticatedSession()).thenAnswer(invocation->authentication.actor());return tokens;
        }
        @Bean SqlSessionFactory sqlSessionFactory(DataSource source) throws Exception {
            var factory=new MybatisSqlSessionFactoryBean();factory.setDataSource(source);var config=new MybatisConfiguration();config.setMapUnderscoreToCamelCase(true);config.setCacheEnabled(false);factory.setConfiguration(config);
            factory.setMapperLocations(new ClassPathResource("mapper/PersonnelAccountMapper.xml"),new ClassPathResource("mapper/MentorWorkflowMapper.xml"),new ClassPathResource("mapper/PersonMapper.xml"),new ClassPathResource("mapper/ManagedPersonMapper.xml"),new ClassPathResource("mapper/MentorAnswerEvidence.xml"), new ClassPathResource("mapper/QualificationMapper.xml"),new ClassPathResource("mapper/RbacMapper.xml"),new ClassPathResource("mapper/RbacOfflineMapper.xml"),new ClassPathResource("mapper/UnifiedMapper.xml"),new ClassPathResource("mapper/PersonBusinessMapper.xml"),new ClassPathResource("mapper/DutyCandidateMapper.xml"));return factory.getObject();
        }
    }
}
