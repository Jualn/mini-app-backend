package cn.jualn.miniapp.module.authorization.service;

import cn.jualn.miniapp.module.person.model.PersonScopeGrant;
import cn.jualn.miniapp.module.authorization.service.root.AuthorizationTestRoot;
import cn.jualn.miniapp.module.authorization.service.access.RbacAuthorizationReader;
import cn.jualn.miniapp.module.authorization.service.catalog.RbacCatalog;
import cn.jualn.miniapp.module.authorization.service.evidence.RbacEvidenceCodec;
import cn.jualn.miniapp.module.authorization.service.governance.UnifiedAuthorizationService;

import cn.jualn.miniapp.module.authorization.support.RbacTime;
import cn.jualn.miniapp.module.authorization.model.UnifiedModels;

import cn.jualn.miniapp.module.person.service.facts.PersonFactReaders;

import cn.dev33.satoken.SaManager;
import cn.jualn.miniapp.MiniAppApplication;
import cn.jualn.miniapp.module.media.api.points.PointMaterial;
import cn.jualn.miniapp.module.media.service.points.PointMaterialProvider;
import cn.jualn.miniapp.third.wx.client.WxClient;
import cn.jualn.miniapp.third.wx.dto.identity.MiniSessionResponse;
import com.fasterxml.jackson.databind.*;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.context.TypeExcludeFilter;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.annotation.*;
import org.springframework.core.type.classreading.MetadataReader;
import org.springframework.core.type.classreading.MetadataReaderFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Real MySQL, full app, QR, Sa/Redis, RBAC source/Assignment governance and person/Points owners.
 * External WeChat login and COS credentials/object/safety are explicit provider doubles. */
@EnabledIfSystemProperty(named="points.integration.jdbcUrl",matches="jdbc:mysql://127[.]0[.]0[.]1:[0-9]+/points_integration_test_[a-z0-9]+")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AuthorizationIntegrationFixture {
    static final ObjectMapper JSON=RbacEvidenceCodec.mapper();
    static final AtomicReference<String> SCENE=new AtomicReference<>();
    static final AtomicReference<Runnable> OFFICIAL_SAFETY_HOOK=new AtomicReference<>();
    static final AtomicReference<Runnable> COS_INSPECTION_HOOK=new AtomicReference<>();
    static final long ROOT=930001,GOVERNOR=930002,STEWARD=930003,REVIEWER=930004,USER=930005,OUTSIDER=930006;
    static final String AUTH="/v1/admin/authorization",PEOPLE="/v1/admin/persons/",SCOPES="/v1/admin/person-management-scopes";
    static final HttpClient HTTP=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    static final Path DIR=Path.of("target/points-integration");
    final List<Map<String,Object>> wire=Collections.synchronizedList(new ArrayList<>());
    final List<String> issued=new ArrayList<>();
    ServletWebServerApplicationContext app;
    JdbcTemplate db;
    String url,base,root,governor,steward,reviewer,user,outsider;
    final Map<Long,String> subjects=new HashMap<>();
    DriverManagerDataSource source(String connection) { return new DriverManagerDataSource(connection+"?sslMode=DISABLED&allowPublicKeyRetrieval=true&connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true",System.getenv().getOrDefault("MANAGED_PERSON_TEST_DB_USER","root"),System.getenv().getOrDefault("MANAGED_PERSON_TEST_DB_PASSWORD","")); }
    @BeforeAll void start() throws Exception {
        url=System.getProperty("points.integration.jdbcUrl");
        String redis=System.getenv("POINTS_INTEGRATION_REDIS_PORT");
        if(redis==null || !redis.matches("[0-9]+")) throw new IllegalStateException("Dedicated owned Redis required");
        Files.createDirectories(DIR);
        String database=url.substring(url.lastIndexOf('/')+1);
        var admin=new JdbcTemplate(source(url.substring(0,url.lastIndexOf('/'))+"/mysql"));
        assertEquals(System.getProperty("points.integration.serverUuid"),admin.queryForObject("SELECT @@server_uuid",String.class));
        assertEquals(0,admin.queryForObject("SELECT COUNT(*) FROM information_schema.schemata WHERE schema_name=?",Integer.class,database));
        admin.execute("CREATE DATABASE "+database);
        Flyway.configure().dataSource(source(url)).load().migrate();
        db=new JdbcTemplate(source(url));
        for(long id=ROOT;id<=OUTSIDER;id++) {
            db.update("INSERT INTO user_profile(id,openid,nickname,status) VALUES(?,?,?,1)",id,"points-integration-"+id,"SYNTHETIC "+id);
            db.update("INSERT INTO rbac_authorization_authority(user_id,version,updated_at) VALUES(?,UUID(),UTC_TIMESTAMP(6))",id);
        }
        AuthorizationTestRoot.bootstrap(url,source(url),ROOT);
        // Event stream XREADGROUP blocks for two seconds; command timeout must exceed it.
        String testClassPath = AuthorizationIntegrationFixture.class.getProtectionDomain().getCodeSource().getLocation().toExternalForm();
        app=(ServletWebServerApplicationContext)new SpringApplicationBuilder(MiniAppApplication.class,Fixture.class)
                .initializers(context -> context.getBeanFactory().registerSingleton("isolatedApplicationScan", new TypeExcludeFilter() {
                    @Override
                    public boolean match(MetadataReader reader, MetadataReaderFactory readers) throws java.io.IOException {
                        return reader.getResource().getURL().toExternalForm().startsWith(testClassPath);
                    }
                })).run(
                "--spring.profiles.active=points-integration","--points.integration.test-policy=FOUR_PROPOSED_STAGES_V1",
                "--logging.config=classpath:logback-unified-integration.xml","--server.address=127.0.0.1","--server.port=0","--spring.datasource.url="+source(url).getUrl(),
                "--spring.datasource.username=${MANAGED_PERSON_TEST_DB_USER:root}","--spring.datasource.password=${MANAGED_PERSON_TEST_DB_PASSWORD:}","--spring.datasource.hikari.minimum-idle=1","--spring.datasource.hikari.maximum-pool-size=2","--spring.datasource.hikari.connection-timeout=2500",
                "--spring.data.redis.host=127.0.0.1","--spring.data.redis.port="+redis,"--spring.data.redis.password=","--spring.data.redis.database=0",
                "--spring.data.redis.timeout=5000ms","--spring.data.redis.connect-timeout=1200ms","--spring.flyway.enabled=false",
                "--sa-token.jwt-secret-key=isolated-points-integration-synthetic-20261018","--sa-token.is-log=false","--logging.level.root=WARN",
                "--admin-auth.qr-login-v2.env-version=develop",
                "--admin-auth.qr-login-v2.create-ip-limit=200","--admin-auth.qr-login-v2.create-global-limit=300",
                "--people-qualification.encryption-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=","--people-qualification.match-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
                "--cos.secret-id=synthetic-id","--cos.secret-key=synthetic-key",
                "--cos.bucket=synthetic-points-1250000000","--cos.region=ap-guangzhou","--cos.public-url-prefix=https://synthetic.invalid",
                "--cos.custom-domain=https://synthetic.invalid","--cos.presign-expire-seconds=3600");
        base="http://127.0.0.1:"+app.getWebServer().getPort();
        assertTrue(SaManager.getSaTokenDao().getClass().getName().contains("Redis"));
        root=qr(ROOT);expect(200,"GET","/v1/admin/authorization/me/duty-options",root,null);duty(GOVERNOR,"PERSON_ORGANIZATION_READ",new UnifiedModels.Target("PLATFORM",null,null));
        duty(STEWARD,"PERSON_IDENTITY_MAINTAIN",new UnifiedModels.Target("PLATFORM",null,null));duty(STEWARD,"PERSON_ORGANIZATION_READ",new UnifiedModels.Target("PLATFORM",null,null));
        duty(REVIEWER,"SERVICE_PROPOSAL_REVIEW",new UnifiedModels.Target("PLATFORM",null,null));
        governor=qr(GOVERNOR);steward=qr(STEWARD);reviewer=qr(REVIEWER);user=ordinary(USER);outsider=ordinary(OUTSIDER);
    }
    @AfterAll void stop() throws Exception {
        try {
            JSON.writerWithDefaultPrettyPrinter().writeValue(DIR.resolve("http.json").toFile(),wire);
            if(db!=null) JSON.writerWithDefaultPrettyPrinter().writeValue(DIR.resolve("auth-facts.json").toFile(),Map.of(
                    "authority",db.queryForList("SELECT user_id,version FROM rbac_authorization_authority ORDER BY user_id"),
                    "assignments",db.queryForList("SELECT id,user_id,role_code,namespace,grant_change_id,revoke_change_id FROM rbac_user_role_assignment"),
                    "offlineEffects",db.queryForList("SELECT id,operation_id,user_id,assignment_id FROM rbac_offline_effect"),
                    "userStatuses",db.queryForList("SELECT id,status,ban_expire_at FROM user_profile ORDER BY id"),
                    "providerDoubles",List.of("external WeChat login/QR generation","COS credentials/object retention/content safety")));
        } finally { if(app!=null) app.close(); }
    }












    void control(PersonScopeGrant.Domain domain,List<PersonScopeGrant.Action> actions,PersonScopeGrant.Target target) throws Exception {
        control(GOVERNOR,domain,actions,target);
    }
    void control(long grantee,PersonScopeGrant.Domain domain,List<PersonScopeGrant.Action> actions,PersonScopeGrant.Target target) throws Exception {
        scope(grantee,target,domain,actions);
    }
    JsonNode scope(long grantee,PersonScopeGrant.Target target,PersonScopeGrant.Domain domain,List<PersonScopeGrant.Action> actions) throws Exception {
        String code=domain==PersonScopeGrant.Domain.IDENTITY?(actions.contains(PersonScopeGrant.Action.MAINTAIN)?"PERSON_IDENTITY_MAINTAIN":"PERSON_IDENTITY_READ")
                :domain==PersonScopeGrant.Domain.POINTS?"POINTS_PERSON_LEDGER":"PERSON_ORGANIZATION_READ";
        return JSON.valueToTree(duty(grantee,code,new UnifiedModels.Target(target.type(),target.personId(),target.organizationId())));
    }
    UnifiedModels.Receipt duty(long grantee,String code,UnifiedModels.Target target) {
        return dutyAs(ROOT,grantee,code,target);
    }
    UnifiedModels.Receipt dutyAs(long actor,long grantee,String code,UnifiedModels.Target target) {
        String token;try {token=actor==ROOT?root:qr(actor);}catch(Exception failure){throw new IllegalStateException(failure);}
        String rootAssignment=app.getBean(RbacAuthorizationReader.class).read(actor).grants().stream().filter(g->"ROOT".equals(g.roleCode())).findFirst().orElseThrow().assignmentId();
        var selection=new UnifiedModels.Selection(code,target,RbacTime.wire(LocalDateTime.now(ZoneOffset.UTC).plusDays(2).withNano(0)),"LEARNING_MANAGE".equals(code)?List.of(target):null);
        var intent=new UnifiedModels.Intent("GRANT",Long.toString(grantee),List.of(selection),rootAssignment,null,null,"explicit isolated duty approval");
        try {
            var preview=write(200,"POST","/v1/admin/authorization/duty-previews",token,intent,Map.of());
            return JSON.treeToValue(write(200,"POST","/v1/admin/authorization/duty-changes",token,new UnifiedModels.Commit(preview.path("previewId").asText(),intent),Map.of()),UnifiedModels.Receipt.class);
        } catch(Exception failure){throw new IllegalStateException(failure);}

    }
    void syntheticUser(long id,boolean admin) {
        db.update("INSERT INTO user_profile(id,openid,nickname,status) VALUES(?,?,?,1)",id,"points-integration-"+id,"EXPLICIT SYNTHETIC R3 "+id);
        db.update("INSERT INTO rbac_authorization_authority(user_id,version,updated_at) VALUES(?,UUID(),UTC_TIMESTAMP(6))",id);
    }
    String organization(String name) throws Exception {
        return write(201,"POST","/v1/admin/organizations",root,Map.of("name",name,"type","PARTY_BRANCH","description","isolated fixture","reason","explicit synthetic directory","verificationReference","test-source"),Map.of()).path("organizationId").asText();
    }
    String subject(long account) throws Exception {
        String known=subjects.get(account);if(known!=null) return known;
        var profile=write(201,"POST","/v1/admin/persons",root,Map.of("realName","EXPLICIT PERSON "+account,"reason","explicit isolated Person fixture","verificationReference","synthetic-source"),Map.of());
        String person=profile.path("personId").asText();assertFalse(person.matches("[0-9]+"));
        var personSlot=expect(200,"GET",PEOPLE+person+"/binding",root,null);var userSlot=expect(200,"GET","/v1/admin/person-account-bindings/"+account,root,null);
        write(201,"POST","/v1/admin/user-person-bindings",root,Map.of("personId",person,"userId",Long.toString(account),"personVersion",profile.path("version").asText(),"personBindingVersion",personSlot.path("version").asText(),"userBindingVersion",userSlot.path("version").asText(),"reason","explicit independent binding fixture","verificationReference","synthetic-source"),Map.of());
        subjects.put(account,person);return person;
    }
    JsonNode currentBinding(String person) throws Exception {return expect(200,"GET",PEOPLE+person+"/binding",root,null).path("binding");}
    void moveBinding(String person,long account) throws Exception {
        var old=currentBinding(person);var profile=expect(200,"GET",PEOPLE+person,root,null);var personSlot=expect(200,"GET",PEOPLE+person+"/binding",root,null);var accountSlot=expect(200,"GET","/v1/admin/person-account-bindings/"+account,root,null);
        write(201,"POST","/v1/admin/user-person-binding-changes",root,Map.of("endedBindings",List.of(Map.of("bindingId",old.path("bindingId").asText(),"version",old.path("version").asText())),"personId",person,"userId",Long.toString(account),"personVersion",profile.path("version").asText(),"personBindingVersion",personSlot.path("version").asText(),"userBindingVersion",accountSlot.path("version").asText(),"reason","atomic account change","verificationReference","synthetic-source"),Map.of());
    }
    void identity(long user,String kind) throws Exception {
        var current=call("GET",PEOPLE+subject(user)+"/identity",root,null,Map.of());checked(200,current);
        var body=new java.util.HashMap<String,Object>();body.put("kind",kind);body.put("reason","explicit synthetic identity change");body.put("verificationReference","test-source");if("RECORD".equals(kind))body.put("stageId","PARTY_ACTIVIST");
        write(200,"POST",PEOPLE+subject(user)+"/identity-changes",root,body,Map.of("If-Match",current.headers().firstValue("ETag").orElseThrow()));
    }
    void person(long user,List<String> organizations) throws Exception {identity(user,"RECORD");memberships(user,organizations);}
    void memberships(long user,List<String> organizations) throws Exception {
        var current=call("GET",PEOPLE+subject(user)+"/memberships",root,null,Map.of());checked(200,current);
        write(200,"PUT",PEOPLE+subject(user)+"/memberships",root,Map.of("verification","VERIFIED","memberships",organizations.stream().map(o->Map.of("organizationId",o)).toList(),"reason","explicit complete synthetic memberships","verificationReference","test-source"),Map.of("If-Match",current.headers().firstValue("ETag").orElseThrow()));
    }
    String material(String token,String name) throws Exception {
        var upload=write(200,"POST","/v1/users/me/points/file-upload-credentials",token,Map.of("files",List.of(Map.of("fileName",name,"kind","PDF","contentType","application/pdf","sizeBytes",128))),Map.of());
        return write(201,"POST","/v1/users/me/points/files",token,Map.of("uploadId",upload.path("uploadId").asText(),"fileIndex",0),Map.of()).path("fileId").asText();
    }
    void revokeDuty(String scope) {
        var service=app.getBean(UnifiedAuthorizationService.class);var intent=new UnifiedModels.Intent("REVOKE",null,null,null,"SCOPE",scope,"isolated source withdrawal");
        var preview=service.preview(ROOT,intent,UUID.randomUUID().toString());service.commit(ROOT,new UnifiedModels.Commit(preview.previewId(),intent),UUID.randomUUID().toString());
    }
    void qualify(String organization) {
        String evidence=UUID.randomUUID().toString();
        db.update("INSERT INTO point_acceptance_evidence VALUES(?,?,'VERIFIED',1,'EXPLICIT_SYNTHETIC_ACCEPTANCE_FIXTURE',UTC_TIMESTAMP(6))",evidence,organization);
        db.update("INSERT INTO point_organization_acceptance VALUES(?,?)",organization,evidence);
    }
    void verifyRoster(String organization) {
        var ids=db.queryForList("SELECT id FROM person_membership WHERE organization_id=? AND ended_event_id IS NULL AND valid_from<=UTC_TIMESTAMP(6) AND (valid_until IS NULL OR valid_until>UTC_TIMESTAMP(6)) ORDER BY id",String.class,organization);
        String digest=RbacCatalog.hash(String.join(",",ids).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        db.update("INSERT INTO person_roster_completeness VALUES(?,'VERIFIED',?,?, 'EXPLICIT_SYNTHETIC_COMPLETE_ROSTER') ON DUPLICATE KEY UPDATE membership_digest=VALUES(membership_digest),version=VALUES(version)",organization,UUID.randomUUID().toString(),digest);
    }
    String ordinary(long who) throws Exception {return expect(200,"POST","/v1/auth/login",null,Map.of("code","points-"+who)).path("data").path("token").asText();}
    String qr(long who) throws Exception {
        String ordinary=ordinary(who);var created=expect(201,"POST","/v1/admin/auth/qr-login-sessions",null,null);
        String scene=SCENE.get();expect(200,"POST","/v1/admin/auth/qr-login-scans",ordinary,Map.of("sceneCode",scene));
        expect(200,"POST","/v1/admin/auth/qr-login-scans:confirm",ordinary,Map.of("sceneCode",scene));
        String token=checked(200,call("POST","/v1/admin/auth/qr-login-sessions/"+created.path("session").path("sessionId").asText()+":consume",null,null,Map.of("X-Admin-Login-Secret",created.path("pollSecret").asText(),"X-Admin-Identity-Representation","RBAC_V1"))).path("token").asText();
        assertFalse(token.isBlank());issued.add(token);return token;
    }
    JsonNode write(int status,String method,String path,String token,Object body,Map<String,String> headers) throws Exception {
        var h=new HashMap<>(headers);h.putIfAbsent("Idempotency-Key",UUID.randomUUID().toString());return checked(status,call(method,path,token,body,h));
    }
    JsonNode expect(int status,String method,String path,String token,Object body) throws Exception {return checked(status,call(method,path,token,body,Map.of()));}
    JsonNode checked(int status,HttpResponse<String> response) throws Exception {assertEquals(status,response.statusCode(),response.uri().getPath()+" "+response.body());if (status == 204) { assertEquals("", response.body()); return com.fasterxml.jackson.databind.node.NullNode.instance; } return JSON.readTree(response.body());}
    HttpResponse<String> call(String method,String path,String token,Object body,Map<String,String> headers) throws Exception {
        var request=HttpRequest.newBuilder(URI.create(base+path)).timeout(Duration.ofSeconds(20));if(token!=null) request.header("Authorization","Bearer "+token);headers.forEach(request::header);
        if(body!=null)request.header("Content-Type","application/json");
        var response=HTTP.send(request.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body))).build(),HttpResponse.BodyHandlers.ofString());
        boolean credentials=path.contains("/auth/") || path.endsWith("file-upload-credentials") || path.endsWith("/access");
        wire.add(Map.of("method",method,"path",path,"status",response.statusCode(),"body",credentials?"<credentials redacted>":JSON.readTree(response.body()),"cacheControl",response.headers().firstValue("Cache-Control").orElse("")));
        return response;
    }
    @Configuration(proxyBeanMethods=false) static class Fixture {
        @Bean @Primary cn.jualn.miniapp.module.article.api.ArticleSafetyChecks isolatedArticleSafety() {return new cn.jualn.miniapp.module.article.api.ArticleSafetyChecks() {
            public void text(long actor,String text) {assertFalse(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive());}
            public void media(long actor,long id,java.util.List<cn.jualn.miniapp.module.media.model.attachment.AttachmentMetadata> media) {assertFalse(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive());}
        };}
        @Bean @Primary cn.jualn.miniapp.module.officialcontent.api.OfficialContentSafetyChecks isolatedOfficialSafety() {return new cn.jualn.miniapp.module.officialcontent.api.OfficialContentSafetyChecks() {
            public void text(long actor,String text) {assertFalse(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive());}
            public void media(long actor,long id,java.util.List<cn.jualn.miniapp.module.media.model.attachment.AttachmentMetadata> media) {assertFalse(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive());var hook=OFFICIAL_SAFETY_HOOK.getAndSet(null);if(hook!=null)hook.run();}
        };}
        @Bean @Primary cn.jualn.miniapp.module.learningtask.api.LearningTaskTextSafety isolatedLearningSafety() {return (actor,text)->{if(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive())throw new IllegalStateException("Safety must run outside transaction");};}
        @Bean @Primary WxClient integrationWx() {
            WxClient wx=mock(WxClient.class);
            when(wx.getMiniSession(anyString())).thenAnswer(i->{String code=i.getArgument(0);if(!code.matches("points-930(?:00[1-6]|1[0-2][0-9])"))throw new IllegalArgumentException("Synthetic users only");var session=new MiniSessionResponse();session.setOpenid("points-integration-"+code.substring(7));session.setSessionKey("synthetic-only");return session;});
            when(wx.generateMiniProgramCode(anyString(),anyString(),anyString(),anyBoolean())).thenAnswer(i->{SCENE.set(i.getArgument(1));var bytes=new java.io.ByteArrayOutputStream();javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(64,64,java.awt.image.BufferedImage.TYPE_INT_RGB),"PNG",bytes);return bytes.toByteArray();});
            return wx;
        }
        @Bean @Primary PointMaterialProvider isolatedCosProvider() { return new PointMaterialProvider() {
            public PointMaterial.Credentials credentials(String id,List<String> keys,LocalDateTime expires) {return new PointMaterial.Credentials("synthetic-private","local",keys,"synthetic-id","synthetic-secret","synthetic-token",expires.toEpochSecond(ZoneOffset.UTC),"https://synthetic.invalid",id,expires);}
            public void retainAndInspect(String source,String retained,long owner,PointMaterial.Declaration declaration) {assertFalse(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive());var hook=COS_INSPECTION_HOOK.getAndSet(null);if(hook!=null)hook.run(); /* Explicit external object + safety provider double. */ }
            public PointMaterial.Access access(String key,LocalDateTime expires) {return new PointMaterial.Access("https://synthetic.invalid/download/"+key+"?synthetic-signed",expires);}
            public void delete(String key) {}
        };}
    }
}
