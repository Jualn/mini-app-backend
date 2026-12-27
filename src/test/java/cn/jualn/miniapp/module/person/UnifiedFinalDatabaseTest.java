package cn.jualn.miniapp.module.person;

import cn.jualn.miniapp.module.person.model.roster.PersonnelWorkbook;
import cn.jualn.miniapp.module.person.model.LocalMembership;
import cn.jualn.miniapp.module.authorization.model.UnifiedModels.*;

import cn.jualn.miniapp.module.activity.service.ActivityTestServices;
import cn.jualn.miniapp.module.activity.model.registration.ActivityRegistrationDetails;
import cn.jualn.miniapp.module.activity.model.registration.RegistrationVersionCondition;
import cn.jualn.miniapp.module.activity.service.notification.ActivityReminderCatchUp;
import cn.jualn.miniapp.module.activity.service.query.ActivityPublicHistory;
import cn.jualn.miniapp.module.activity.service.registration.ActivityFormPolicy;
import cn.jualn.miniapp.module.activity.service.registration.ActivityParticipationPolicy;
import cn.jualn.miniapp.module.activity.service.registration.ActivityRegistrationService;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.context.UserContext;
import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.module.authorization.service.access.BusinessAuthorizationLease;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.authorization.service.access.RbacAuthorizationReader;
import cn.jualn.miniapp.module.authorization.service.access.TransactionalAuthorization;
import cn.jualn.miniapp.module.authorization.service.governance.UnifiedAuthorizationService;
import cn.jualn.miniapp.module.authorization.service.governance.UnifiedAuthorizationQueries;
import cn.jualn.miniapp.module.authorization.mapper.RbacMapper;
import cn.jualn.miniapp.module.authorization.support.RbacTime;
import cn.jualn.miniapp.module.activity.mapper.*;
import cn.jualn.miniapp.module.activity.service.registration.ActivityRegistrationForms;
import cn.jualn.miniapp.module.activity.service.registration.ActivityRegistrationRecords;
import cn.jualn.miniapp.module.timeline.service.TimelineService;
import cn.jualn.miniapp.module.timeline.model.TimelineFact;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Fresh identified local schema. Real MySQL, migrations, authorization and transactions.
 * Session identity and Timeline inputs are explicit adapters; no WeChat/provider claim. */
@org.junit.jupiter.api.condition.EnabledIfSystemProperty(named="managed.person.test.jdbcUrl",matches="jdbc:mysql://127[.]0[.]0[.]1:[0-9]+/independent_person_test_[a-z0-9]+")
class UnifiedFinalDatabaseTest extends ManagedPersonDatabaseHttpTest {
    RbacAuthorizationReader reader(){return context.getBean(RbacAuthorizationReader.class);}
    UnifiedAuthorizationService unified(){return context.getBean(UnifiedAuthorizationService.class);}
    UnifiedAuthorizationQueries queries(){return context.getBean(UnifiedAuthorizationQueries.class);}
    String root(){return context.getBean(RbacMapper.class).assignments(1).stream().filter(a->"ROOT".equals(a.getRoleCode())).findFirst().orElseThrow().getId();}
    String expiry(){return RbacTime.wire(LocalDateTime.now(ZoneOffset.UTC).plusDays(1).toLocalDate().atStartOfDay());}
    Receipt grant(long actor,long user,String authority,String code,Target target){
        var i=new Intent("GRANT",Long.toString(user),List.of(new Selection(code,target,expiry(),null)),authority,null,null,"isolated explicit appointment");
        var p=unified().preview(actor,i,key());return unified().commit(actor,new Commit(p.previewId(),i),key());
    }
    void revoke(String type,String id){var i=new Intent("REVOKE",null,null,null,type,id,"isolated withdrawal");var p=unified().preview(1,i,key());unified().commit(1,new Commit(p.previewId(),i),key());}

    @Test void unifiedFinalDelegationAdmissionCandidatesAndIndependentSources() throws Exception {
        long delegate=user(),staff=user();
        var selection=new Selection("MENTOR_MANAGE",new Target("PLATFORM",null,null),expiry(),null);
        var a=unified().grantAuthority(1,new AuthorityRequest(Long.toString(delegate),List.of(selection),"INDEPENDENT_APPROVAL",expiry(),"isolated independent authority"),key());
        assertTrue(reader().read(delegate).canUseAdmin());assertTrue(reader().read(delegate).grants().isEmpty());
        var targets=queries().targetOptions(delegate,a.authorityId(),"MENTOR_MANAGE",null,null,20,null);
        var targetWire=wire("GET","/v1/admin/authorization/me/target-options?authorityId="+root()+"&dutyCode=MENTOR_MANAGE",null,null,null,"application/json",200);
        assertEquals("PLATFORM",targetWire.body().path("items").get(0).path("target").path("type").asText());
        wire("GET","/v1/admin/authorization/me/target-options?authorityId="+root()+"&dutyCode=MENTOR_MANAGE&unexpected=x",null,null,null,"application/json",400);
        wire("GET","/v1/admin/authorization/me/recipient-options?authorityId="+root()+"&dutyCode=MENTOR_MANAGE&targetType=PLATFORM&pageSize=1",null,null,null,"application/json",200);

        // A second healthy read cannot be a 503. Fail this isolated session dependency once.
        var tokens = context.getBean(cn.jualn.miniapp.module.admin.auth.service.AdminTokenService.class);
        doThrow(cn.jualn.miniapp.module.authorization.support.RbacProblems.unavailable())
                .when(tokens).requireAuthenticatedSession();
        try {
            var unavailable=wire("GET","/v1/admin/authorization/me/target-options?authorityId="+root()+"&dutyCode=MENTOR_MANAGE",null,null,null,"application/json",503);
            assertEquals("/problems/unified-authorization-unavailable",unavailable.body().path("type").asText());
        } finally {
            doAnswer(invocation -> auth.actor()).when(tokens).requireAuthenticatedSession();
        }
        assertEquals(1,targets.items().size());assertEquals("PLATFORM",targets.items().get(0).target().type());
        var first=queries().recipientOptions(delegate,a.authorityId(),"MENTOR_MANAGE",selection.target(),null,null,1,null);
        assertEquals(1,first.items().size());assertNotNull(first.nextCursor());
        assertFalse(reader().read(delegate).allows("user:read","USER"));
        var p=create("Unbound candidate name");
        var named=queries().recipientOptions(delegate,a.authorityId(),"MENTOR_MANAGE",selection.target(),null,"Unbound candidate name",20,null);
        assertEquals("PERSON_UNBOUND",named.items().get(0).bindingState());assertNull(named.items().get(0).userId());assertFalse(named.items().get(0).selectable());
        assertThrows(ContractProblemException.class,()->queries().recipientOptions(delegate,a.authorityId(),"MENTOR_MANAGE",selection.target(),null,null,1,first.nextCursor()));
        var freshPage=queries().recipientOptions(delegate,a.authorityId(),"MENTOR_MANAGE",selection.target(),null,null,1,null);
        db.update("UPDATE user_profile SET nickname='changed candidate',profile_revision=profile_revision+1 WHERE id=?",staff);
        assertEquals(400,assertThrows(ContractProblemException.class,()->queries().recipientOptions(delegate,a.authorityId(),"MENTOR_MANAGE",selection.target(),null,null,1,freshPage.nextCursor())).getStatus().value());
        var granted=grant(delegate,staff,a.authorityId(),"MENTOR_MANAGE",selection.target());
        assertTrue(reader().read(staff).allowsWork("MENTOR_MANAGE","MENTOR","mentor:qualification-manage"));
        var ownPerson=create("self approval must fail");bindings.createUserPersonBinding(1,bind(ownPerson,staff),key());
        assertEquals(403,assertThrows(ContractProblemException.class,()->context.getBean(cn.jualn.miniapp.module.person.service.qualification.MentorManagementService.class)
                .put(staff,ownPerson.value().personId(),new cn.jualn.miniapp.module.person.model.qualification.MentorQualification.ProfileWrite("position","unit","checked","synthetic"),key(),null,"*")).getStatus().value());
        var independent=grant(1,staff,root(),"MENTOR_MANAGE",selection.target());
        revoke("DELEGATION_AUTHORITY",a.authorityId());
        assertFalse(reader().read(delegate).canUseAdmin());assertTrue(reader().read(staff).allowsWork("MENTOR_MANAGE","MENTOR","mentor:qualification-manage"));
        assertThrows(ContractProblemException.class,()->queries().targetOptions(delegate,a.authorityId(),"MENTOR_MANAGE",null,null,20,null));
        revoke("SCOPE",independent.scopeGrantIds().get(0));assertFalse(reader().read(staff).canUseAdmin());
    }
    @Test void unifiedFinalRegistrationInvalidationArbitratesVersionsAndCannotBeRestored() throws Exception {

        long disposer=user(),observer=user(),applicant=user();Target platform=new Target("PLATFORM",null,null);
        grant(1,disposer,root(),"ACTIVITY_REGISTRATION_DISPOSE",platform);grant(1,observer,root(),"ACTIVITY_REGISTRATION_READ",platform);
        var factory=new MybatisSqlSessionFactoryBean();factory.setDataSource(context.getBean(javax.sql.DataSource.class));
        var config=new MybatisConfiguration();config.setMapUnderscoreToCamelCase(true);config.setCacheEnabled(false);factory.setConfiguration(config);
        factory.setMapperLocations(new ClassPathResource("mapper/ActivityAudienceProjection.xml"),
                new ClassPathResource("mapper/ActivityMapper.xml"),new ClassPathResource("mapper/ActivityRegistrationMapper.xml"));
        var session=new SqlSessionTemplate(factory.getObject());var activities=session.getMapper(ActivityMapper.class);var registrations=session.getMapper(ActivityRegistrationMapper.class);
        var timeline=mock(TimelineService.class);var end=new TimelineFact();end.setNodeType("REGISTRATION_END");end.setStartPrecision(2);end.setStartTime(LocalDateTime.now(ZoneId.of("Asia/Shanghai")).plusDays(1));
        var main=new TimelineFact();main.setNodeType("ACTIVITY_START");main.setStartPrecision(2);main.setStartTime(LocalDateTime.now(ZoneId.of("Asia/Shanghai")).plusDays(2));
        when(timeline.listTimelinesByTarget(any(),anyLong())).thenReturn(List.of(end,main));
        var current=new CurrentAuthorization(reader());org.springframework.test.util.ReflectionTestUtils.setField(current,"lease",new BusinessAuthorizationLease(context.getBean(TransactionalAuthorization.class),reader()));
        var visibility = ActivityTestServices.publicVisibility();
        var participation = ActivityTestServices.publicParticipation();
        var forms = new ActivityRegistrationForms(visibility, activities, registrations, new ActivityParticipationPolicy(), timeline);
        var personal = new ActivityRegistrationRecords(activities, registrations, forms, participation, mock(ActivityPublicHistory.class));
        var target = new ActivityRegistrationService(visibility, participation, current, activities, registrations, forms, personal,
                mock(ActivityReminderCatchUp.class), mock(cn.jualn.miniapp.module.activity.service.registration.ActivityRegistrationPolicyService.class));
        var proxy = new org.springframework.aop.framework.ProxyFactory(target);
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new org.springframework.transaction.interceptor.TransactionInterceptor(
                context.getBean(DataSourceTransactionManager.class), new org.springframework.transaction.annotation.AnnotationTransactionAttributeSource()));
        var service = (ActivityRegistrationService) proxy.getProxy();
        db.update("INSERT INTO activity(user_id,title,summary,registration_mode,participant_mode,publish_status,lifecycle_status,form_schema,form_version,capacity,capacity_unit) VALUES(?,'final registration','test',2,1,1,0,?,'f1',1,1)",applicant,"{\"fields\":[{\"fieldKey\":\"student\",\"purpose\":\"NAME\",\"displayOrder\":0,\"label\":\"Name\",\"type\":\"text\",\"required\":true,\"maxLength\":120}],\"allowModification\":true}");
        long activity=db.queryForObject("SELECT MAX(id) FROM activity",Long.class);
        db.update("INSERT INTO activity_registration(activity_id,user_id,form_data,status,form_version,submitted_at,created_at,updated_at) VALUES(?,?,'{\"student\":\"original\"}',1,'f1',NOW(),NOW(),NOW())",activity,applicant);
        long id=db.queryForObject("SELECT MAX(id) FROM activity_registration",Long.class);var initial=new RegistrationVersionCondition(id,1);
        try {
            sessionActor(observer);assertThrows(ContractProblemException.class,()->service.invalidateContract(activity,id,"denied",initial));
            sessionActor(disposer);
            assertEquals(404,assertThrows(ContractProblemException.class,()->service.invalidateContract(activity+99999,id,"wrong activity",initial)).getStatus().value());
            assertEquals(428,assertThrows(ContractProblemException.class,()->service.invalidateContract(activity,id,"required",null)).getStatus().value());
            var results=race(()->{sessionActor(disposer);return service.invalidateContract(activity,id,"first A",initial);},()->{sessionActor(disposer);return service.invalidateContract(activity,id,"first B",initial);});
            assertEquals(1,results.stream().filter(ActivityRegistrationDetails.class::isInstance).count(),results.toString());
            assertEquals(1,results.stream().filter(x->x instanceof ContractProblemException e && e.getStatus().value()==412).count());
            sessionActor(disposer);var row=registrations.selectById(id);assertEquals(2,row.getStatus());assertEquals(2,row.getContractVersion());
            String firstReason=row.getInvalidReason();var currentVersion=new RegistrationVersionCondition(id,2);
            assertEquals(firstReason,service.invalidateContract(activity,id,"must not replace",currentVersion).getInvalidReason());
            assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM activity_registration WHERE activity_id=? AND status=1",Integer.class,activity));
            UserContext.setUserId(applicant);
            var rejected=assertThrows(ContractProblemException.class,()->service.submitContract(activity,"f1",ActivityFormPolicy.parse("[{\"fieldKey\":\"student\",\"value\":\"original\"}]"),currentVersion,null));
            assertEquals("/problems/registration-invalidated",rejected.getType());
            assertEquals(0,registrations.restoreVersioned(id,1,"{}","f1",LocalDateTime.now()));
            assertEquals(0,registrations.restoreVersioned(id,2,"{}","f1",LocalDateTime.now()));
            assertEquals(firstReason,registrations.selectById(id).getInvalidReason());
            long other=user();db.update("INSERT INTO activity_registration(activity_id,user_id,form_data,status,form_version,submitted_at,created_at,updated_at) VALUES(?,?,'{\"student\":\"other\"}',1,'f1',NOW(),NOW(),NOW())",activity,other);
            long competing=db.queryForObject("SELECT MAX(id) FROM activity_registration",Long.class);var observed=new RegistrationVersionCondition(competing,1);
            var competition=race(()->{sessionActor(disposer);return service.invalidateContract(activity,competing,"administrative race",observed);},()->{UserContext.setUserId(other);try{return service.cancelMineContract(activity,observed);}finally{UserContext.clear();}});
            assertEquals(1,competition.stream().filter(ActivityRegistrationDetails.class::isInstance).count(),competition.toString());
            assertEquals(1,competition.stream().filter(x->x instanceof ContractProblemException e && e.getStatus().value()==412).count());
            assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM activity_registration WHERE activity_id=? AND status=1",Integer.class,activity));
            long unknownUser=user();db.update("INSERT INTO activity_registration(activity_id,user_id,form_data,status,form_version,submitted_at,created_at,updated_at) VALUES(?,?,'{}',1,'f1',NOW(),NOW(),NOW())",activity,unknownUser);
            long unknown=db.queryForObject("SELECT MAX(id) FROM activity_registration",Long.class);
            when(timeline.listTimelinesByTarget(any(),anyLong())).thenReturn(List.of(end));sessionActor(disposer);
            assertEquals(409,assertThrows(ContractProblemException.class,()->service.invalidateContract(activity,unknown,"unknown main time",new RegistrationVersionCondition(unknown,1))).getStatus().value());
            main.setStartTime(LocalDateTime.now(ZoneId.of("Asia/Shanghai")).minusHours(1));when(timeline.listTimelinesByTarget(any(),anyLong())).thenReturn(List.of(end,main));
            assertEquals(409,assertThrows(ContractProblemException.class,()->service.invalidateContract(activity,unknown,"already started",new RegistrationVersionCondition(unknown,1))).getStatus().value());
            assertEquals(1,registrations.selectById(unknown).getContractVersion());
        } finally {UserContext.clear();cn.dev33.satoken.SaManager.getSaTokenContext().clearContext();}
    }
    @Test void unifiedFinalUpgradePreservesHistoryAndRegistrationFacts() {
        String url=System.getProperty("managed.person.test.jdbcUrl"),upgrade=url+"_v91_upgrade",schema=upgrade.substring(upgrade.lastIndexOf('/')+1);
        var admin=new org.springframework.jdbc.core.JdbcTemplate(source(url.substring(0,url.lastIndexOf('/'))+"/mysql"));
        assertEquals(0,admin.queryForObject("SELECT COUNT(*) FROM information_schema.schemata WHERE schema_name=?",Integer.class,schema));
        admin.execute("CREATE DATABASE "+schema);
        var ds=source(upgrade);org.flywaydb.core.Flyway.configure().dataSource(ds).target("90").load().migrate();
        var old=new org.springframework.jdbc.core.JdbcTemplate(ds);
        old.update("INSERT INTO user_profile(id,openid) VALUES(1,'upgrade-owner')");
        old.update("INSERT INTO rbac_authorization_authority(user_id,source,version,updated_at) VALUES(1,'ASSIGNMENT',?,UTC_TIMESTAMP(6))",key());
        old.update("INSERT INTO rbac_user_role_assignment(id,user_id,role_code,namespace,scope_type,granted_at,version,grant_change_id) VALUES(?,1,'ROOT','AUTHORIZATION','GLOBAL',UTC_TIMESTAMP(6),?,?)",key(),key(),key());
        old.update("INSERT INTO activity(id,user_id,title,summary) VALUES(1,1,'upgrade history','preserve')");
        old.update("INSERT INTO activity_registration(activity_id,user_id,form_data,status,submitted_at,invalidated_at,invalidated_by,invalid_reason) VALUES(1,1,'{}',3,NOW(),NOW(),1,'retained reason')");
        var before=old.queryForList("SELECT * FROM rbac_user_role_assignment");
        var flyway=org.flywaydb.core.Flyway.configure().dataSource(ds).target("91").load();assertEquals(1,flyway.migrate().migrationsExecuted);flyway.validate();assertEquals(0,flyway.migrate().migrationsExecuted);
        assertEquals(before,old.queryForList("SELECT * FROM rbac_user_role_assignment"));
        assertEquals(3,old.queryForObject("SELECT status FROM activity_registration",Integer.class));assertEquals("retained reason",old.queryForObject("SELECT invalid_reason FROM activity_registration",String.class));
        assertEquals("NOT_READY",old.queryForObject("SELECT readiness FROM rbac_role WHERE code='REGISTRATION_DISPOSER_V1'",String.class));
        assertEquals(500,old.queryForObject("SELECT CHARACTER_MAXIMUM_LENGTH FROM information_schema.columns WHERE table_schema=? AND table_name='activity_registration' AND column_name='invalid_reason'",Integer.class,schema));
        assertEquals(1,old.queryForObject("SELECT COUNT(DISTINCT catalog_digest) FROM rbac_permission_definition",Integer.class));
    }

    @Test void unifiedFinalGrowthOwnerProjectionUsesRealCommentParentAndScopedSummary() throws Exception {
        long staff=user();grant(1,staff,root(),"POST_MODERATE",new Target("PLATFORM",null,null));
        String organization = organizationFacts().createOrganization(1,
                new cn.jualn.miniapp.module.person.service.facts.ChangePersonOrganization(
                        "Growth scope", "", null, "checked", "synthetic", "PARTY_BRANCH"), key()).value().organizationId();
        var factory=new MybatisSqlSessionFactoryBean();factory.setDataSource(context.getBean(javax.sql.DataSource.class));var config=new MybatisConfiguration();config.setMapUnderscoreToCamelCase(true);config.setCacheEnabled(false);config.addMapper(cn.jualn.miniapp.module.post.mapper.GrowthRecordMapper.class);factory.setConfiguration(config);
        factory.setMapperLocations(new ClassPathResource("mapper/GrowthContentMapper.xml"),new ClassPathResource("mapper/AdminContentMapper.xml"),new ClassPathResource("mapper/ContentAuditLogMapper.xml"));
        var session=new SqlSessionTemplate(factory.getObject());var links=session.getMapper(cn.jualn.miniapp.module.post.mapper.GrowthRecordMapper.class);
        var access=new cn.jualn.miniapp.module.post.service.growth.GrowthRecordAccess(links,mock(cn.jualn.miniapp.module.post.mapper.PostMapper.class),mock(cn.jualn.miniapp.module.post.api.GrowthQualification.class),new CurrentAuthorization(reader()),mock(cn.jualn.miniapp.module.user.service.account.UserAccountService.class));
        var resolver=new cn.jualn.miniapp.module.content.service.target.GrowthManagementTargets(session.getMapper(cn.jualn.miniapp.module.content.mapper.GrowthContentMapper.class),access);
        db.update("INSERT INTO post(user_id,title,content,status,post_type) VALUES(1,'growth','test',2,'NORMAL')");long post=db.queryForObject("SELECT MAX(id) FROM post",Long.class);
        db.update("INSERT INTO post_growth_record(post_id,person_id,organization_id,record_type) VALUES(?,'retained-person',?,'GROWTH')",post,organization);
        db.update("INSERT INTO comment(user_id,content,target_type,target_id,status) VALUES(1,'comment',1,?,1)",post);long comment=db.queryForObject("SELECT MAX(id) FROM comment",Long.class);
        var target=resolver.resolve("comment",comment).target();assertEquals("POST",target.namespace());assertEquals("ORGANIZATION",target.businessTarget().type());assertEquals(organization,target.businessTarget().organizationId());
        assertTrue(access.allowedAdmin(post,1,"POST_MODERATE","content:read","post:dispose"));assertFalse(access.allowedAdmin(post,staff,"POST_MODERATE","content:read","post:dispose"));
        assertTrue(access.organizations(1,"POST_MODERATE","content:read").contains(organization));assertTrue(access.organizations(staff,"POST_MODERATE","content:read").isEmpty());
        db.update("INSERT INTO activity(user_id,title,summary) VALUES(1,'parent','test')");long activity=db.queryForObject("SELECT MAX(id) FROM activity",Long.class);
        db.update("INSERT INTO comment(user_id,content,target_type,target_id,status) VALUES(1,'activity comment',2,?,1)",activity);long activityComment=db.queryForObject("SELECT MAX(id) FROM comment",Long.class);
        var ordinary=resolver.resolve("comment",activityComment).target();assertEquals("ACTIVITY",ordinary.namespace());assertEquals("PLATFORM",ordinary.businessTarget().type());
        var summaries=session.getMapper(cn.jualn.miniapp.module.content.mapper.AdminContentMapper.class);
        assertEquals(2,summaries.selectGrowthSummary(null,"ALL",null,List.of(organization)).getPublished());
        assertEquals(0,summaries.selectGrowthSummary(null,"ALL",null,List.of("another-org")).getPublished());
        // Multiple effects for one target on the same day count once, even after restoration.
        db.update("INSERT INTO post_management_history(post_id,operator_id,action,reason,revision,created_at) VALUES(?,1,'TAKE_DOWN','test',1,NOW()),(?,1,'RESTORE','test',1,NOW()),(?,1,'TAKE_DOWN','test',1,NOW())",post,post,post);
        db.update("INSERT INTO comment_management_history(comment_id,operator_id,action,reason,created_at) VALUES(?,1,'TAKE_DOWN','test',NOW())",activityComment);
        db.update("UPDATE comment SET deleted_at=NOW(),status=3 WHERE id=?",comment);
        assertEquals(1,summaries.selectGrowthSummary(null,"ALL",null,List.of(organization)).getRemovedToday());
        assertEquals(0,summaries.selectGrowthSummary(null,"ALL",null,List.of("another-org")).getRemovedToday());
        assertEquals(0,summaries.selectScopedSummary(null,List.of("POST")).getRemovedToday());
        assertEquals(1,summaries.selectScopedSummary("comment",List.of("ACTIVITY")).getRemovedToday());
        db.update("UPDATE post SET content='literal %_ marker' WHERE id=?",post);
        assertEquals(List.of(post),summaries.selectGrowthPage("%_",null,"post",null,null,"latest",null,null,null,null,
                null,null,null,"ALL",null,List.of(organization),10,List.of("POST")).stream().map(row->row.getId()).toList());
        assertTrue(summaries.selectGrowthPage("missing%",null,"post",null,null,"latest",null,null,null,null,
                null,null,null,"ALL",null,List.of(organization),10,List.of("POST")).isEmpty());
        assertNotNull(session.getMapper(cn.jualn.miniapp.module.audit.mapper.ContentAuditLogMapper.class).selectGrowthReviewSummary(List.of("POST"),"ALL",null,List.of(organization)));

        // A platform moderator may read this organization only through the new POST_READ grant.
        // Its read permission must not be combined with the unrelated platform disposal grant.
        grant(1, staff, root(), "POST_READ", new Target("ORGANIZATION", null, organization));
        assertFalse(access.allowedAdmin(post, staff, "POST_MODERATE", "content:read", "post:dispose"));
        assertTrue(access.allowedAdmin(post, staff, "POST_MODERATE", "content:read"));
        assertTrue(access.allowedAdmin(post, 1, "POST_MODERATE", "content:read", "post:dispose"));
    }
    @Test void unifiedFinalCandidateScopeFiltersBeforeSearchAndPinsMemberCycle() {

        var change=new cn.jualn.miniapp.module.person.service.facts.ChangePersonOrganization("Same organization name","",null,"checked","synthetic","PARTY_BRANCH");
        String org=organizationFacts().createOrganization(1,change,key()).value().organizationId(),hidden=organizationFacts().createOrganization(1,change,key()).value().organizationId();
        long delegate=user(),staff=user(),outsider=user();var rootPerson=create("candidate root");var delegatePerson=create("candidate delegate");var staffPerson=create("inside scoped person");var hiddenPerson=create("outside secret person");
        for(var p:List.of(rootPerson,delegatePerson,staffPerson))context.getBean(cn.jualn.miniapp.module.person.service.facts.PersonMembershipFacts.class).changeLocalMembership(1,p.value().personId(),org,new LocalMembership.LocalMemberChange(LocalMembership.LocalMemberKind.JOIN,"checked","synthetic"),key(),context.getBean(cn.jualn.miniapp.module.person.service.facts.PersonMembershipFacts.class).localMembership(1,p.value().personId(),org).etag());
        context.getBean(cn.jualn.miniapp.module.person.service.facts.PersonMembershipFacts.class).changeLocalMembership(1,hiddenPerson.value().personId(),hidden,new LocalMembership.LocalMemberChange(LocalMembership.LocalMemberKind.JOIN,"checked","synthetic"),key(),context.getBean(cn.jualn.miniapp.module.person.service.facts.PersonMembershipFacts.class).localMembership(1,hiddenPerson.value().personId(),hidden).etag());
        // Root membership fixture uses a trusted roster binding; Person/membership/source decisions stay real.
        db.update("INSERT INTO person_account_binding(id,user_id,person_id,status,revision,started_at,verification_method,source_reference,started_by) VALUES(?,1,?,'ACTIVE',1,UTC_TIMESTAMP(6),'ROSTER_EXACT_MATCH','isolated roster',2)",key(),rootPerson.value().personId());
        bindings.createUserPersonBinding(1,bind(delegatePerson,delegate),key());bindings.createUserPersonBinding(1,bind(staffPerson,staff),key());bindings.createUserPersonBinding(1,bind(hiddenPerson,outsider),key());
        var selection=new Selection("ORG_MEMBER_READ",new Target("ORGANIZATION",null,org),expiry(),null);
        var authority=unified().grantAuthority(1,new AuthorityRequest(Long.toString(delegate),List.of(selection),"SAME_ORGANIZATION_MEMBERS",expiry(),"isolated exact source"),key());
        var targets=queries().targetOptions(delegate,authority.authorityId(),"ORG_MEMBER_READ","ORGANIZATION","Same organization name",20,null);
        assertEquals(1,targets.items().size());assertEquals(org,targets.items().get(0).target().organizationId());
        var result=queries().recipientOptions(delegate,authority.authorityId(),"ORG_MEMBER_READ",selection.target(),null,"outside secret",20,null);assertTrue(result.items().isEmpty());
        assertEquals(404,assertThrows(ContractProblemException.class,()->queries().recipientOptions(delegate,authority.authorityId(),"ORG_MEMBER_READ",new Target("ORGANIZATION",null,hidden),null,null,20,null)).getStatus().value());
        assertFalse(reader().read(delegate).allows("organization:read","ORGANIZATION"));
        var dependent=grant(delegate,staff,authority.authorityId(),"ORG_MEMBER_READ",selection.target());
        var first=queries().recipientOptions(delegate,authority.authorityId(),"ORG_MEMBER_READ",selection.target(),null,null,1,null);assertNotNull(first.nextCursor());
        var member=context.getBean(cn.jualn.miniapp.module.person.service.facts.PersonMembershipFacts.class).localMembership(1,staffPerson.value().personId(),org);
        context.getBean(cn.jualn.miniapp.module.person.service.facts.PersonMembershipFacts.class).changeLocalMembership(1,staffPerson.value().personId(),org,new LocalMembership.LocalMemberChange(LocalMembership.LocalMemberKind.REMOVE,"checked","synthetic"),key(),member.etag());
        assertFalse(reader().read(staff).canUseAdmin());
        assertThrows(ContractProblemException.class,()->queries().recipientOptions(delegate,authority.authorityId(),"ORG_MEMBER_READ",selection.target(),null,null,1,first.nextCursor()));
        context.getBean(cn.jualn.miniapp.module.person.service.facts.PersonMembershipFacts.class).changeLocalMembership(1,staffPerson.value().personId(),org,new LocalMembership.LocalMemberChange(LocalMembership.LocalMemberKind.JOIN,"checked","synthetic"),key(),context.getBean(cn.jualn.miniapp.module.person.service.facts.PersonMembershipFacts.class).localMembership(1,staffPerson.value().personId(),org).etag());
        assertFalse(reader().read(staff).canUseAdmin());
    }

    @Test void businessAuthorizationMentorScopesAndOperationsDoNotCross() {
        var workflow=context.getBean(cn.jualn.miniapp.module.person.service.qualification.MentorWorkflowService.class);
        var mentors=context.getBean(cn.jualn.miniapp.module.person.service.qualification.MentorManagementService.class);
        var created=workflow.create(1,new cn.jualn.miniapp.module.person.model.MentorIntake.Create("Mentor A","Lecturer","College","verified","source-a"),key());
        var other=workflow.create(1,new cn.jualn.miniapp.module.person.model.MentorIntake.Create("Mentor B","Lecturer","College","verified","source-b"),key());
        long staff=user();String p=created.value().personId();
        String nonMentor=create("NotMentorCandidate").value().personId();
        assertTrue(queries().targetOptions(1,root(),"MENTOR_PROFILE_MAINTAIN","PERSON","NotMentorCandidate",20,null).items().isEmpty());
        assertThrows(ContractProblemException.class,()->grant(1,staff,root(),"MENTOR_PROFILE_MAINTAIN",new Target("PERSON",nonMentor,null)));
        grant(1,staff,root(),"MENTOR_PROFILE_MAINTAIN",new Target("PERSON",p,null));
        assertFalse(reader().read(staff).allows("identity:read","IDENTITY"));
        assertEquals(1,mentors.list(staff,1,20,null,null).totalItems());
        assertEquals(List.of("READ","MAINTAIN_PROFILE"),mentors.get(staff,p).value().allowedOperations());
        assertEquals(404,assertThrows(ContractProblemException.class,()->mentors.get(staff,other.value().personId())).getStatus().value());
        var body=new cn.jualn.miniapp.module.person.model.qualification.MentorQualification.ProfileWrite("Updated","College","verified","source");
        mentors.put(staff,p,body,key(),mentors.get(staff,p).etag(),null);
        assertEquals(403,assertThrows(ContractProblemException.class,()->mentors.put(staff,other.value().personId(),body,key(),null,"*")).getStatus().value());
        assertEquals(403,assertThrows(ContractProblemException.class,()->workflow.create(staff,new cn.jualn.miniapp.module.person.model.MentorIntake.Create("No permission","Lecturer","College","verified","source"),key())).getStatus().value());
        assertEquals(403,assertThrows(ContractProblemException.class,()->mentors.change(staff,p,new cn.jualn.miniapp.module.person.model.qualification.MentorQualification.QualificationChange("APPROVE",null,"verified","source"),key(),mentors.get(staff,p).etag())).getStatus().value());
    }

    @Test void businessAuthorizationReplacementAndCompleteRevocationAreAtomicAndIndependent() {
        long staff=user();var platform=new Target("PLATFORM",null,null);
        var first=grant(1,staff,root(),"MENTOR_READ",platform);
        var independent=grant(1,staff,root(),"MENTOR_READ",platform);
        String scope=first.scopeGrantIds().get(0),assignment=first.assignmentIds().get(0);
        var replace=new Intent("REPLACE",Long.toString(staff),List.of(new Selection("MENTOR_PROFILE_MAINTAIN",platform,expiry(),null)),root(),"AUTHORIZATION",scope,"change operation");
        var preview=unified().preview(1,replace,key());String command=key();var replaced=unified().commit(1,new Commit(preview.previewId(),replace),command);
        assertEquals(replaced,unified().commit(1,new Commit(preview.previewId(),replace),command));
        assertNotNull(db.queryForObject("SELECT revoked_at FROM rbac_user_role_assignment WHERE id=?",java.time.LocalDateTime.class,assignment));
        assertNotNull(db.queryForObject("SELECT revoked_at FROM person_business_scope WHERE id=?",java.time.LocalDateTime.class,scope));
        assertTrue(reader().read(staff).allows("mentor:read","MENTOR"));
        String replacementScope=replaced.scopeGrantIds().get(0);
        var rollback=new Intent("REPLACE",Long.toString(staff),List.of(new Selection("MENTOR_BINDING_MANAGE",platform,expiry(),null)),root(),"AUTHORIZATION",replacementScope,"must rollback");
        var before=unified().preview(1,rollback,key());
        db.execute("CREATE TRIGGER mentor_replacement_failure BEFORE INSERT ON rbac_user_role_assignment FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='synthetic replacement failure'");
        try { assertThrows(RuntimeException.class,()->unified().commit(1,new Commit(before.previewId(),rollback),key())); }
        finally { db.execute("DROP TRIGGER mentor_replacement_failure"); }
        assertNull(db.queryForObject("SELECT revoked_at FROM person_business_scope WHERE id=?",java.time.LocalDateTime.class,replacementScope));
        var revoke=new Intent("REVOKE",null,null,null,"AUTHORIZATION",replacementScope,"end this authorization");
        var rev=unified().preview(1,revoke,key());unified().commit(1,new Commit(rev.previewId(),revoke),key());
        assertFalse(reader().read(staff).allows("mentor:profile-maintain","MENTOR"));
        assertTrue(reader().read(staff).allows("mentor:read","MENTOR"));
        assertNull(db.queryForObject("SELECT revoked_at FROM person_business_scope WHERE id=?",java.time.LocalDateTime.class,independent.scopeGrantIds().get(0)));
    }

    @Test void businessAuthorizationMentorCreationReplayAndBindingKeepOriginalPerson() {
        var workflow=context.getBean(cn.jualn.miniapp.module.person.service.qualification.MentorWorkflowService.class);
        var mentors=context.getBean(cn.jualn.miniapp.module.person.service.qualification.MentorManagementService.class);
        long creator=user(),binder=user(),accountA=user(),accountB=user();var platform=new Target("PLATFORM",null,null);
        grant(1,creator,root(),"MENTOR_CREATE",platform);
        var command=new cn.jualn.miniapp.module.person.model.MentorIntake.Create("Accountless mentor","Lecturer","College","verified","source");String request=key();
        var result=workflow.create(creator,command,request);String p=result.value().personId();
        assertEquals(p,workflow.create(creator,command,request).value().personId());
        assertEquals("UNBOUND",result.value().bindingState());assertEquals("NOT_GRANTED",result.value().qualificationStatus());
        assertTrue(workflow.candidates(creator,"Accountless mentor",1,20).items().stream().anyMatch(c->c.personId().equals(p)));
        grant(1,binder,root(),"MENTOR_BINDING_MANAGE",new Target("PERSON",p,null));
        var initial=bindings.getMentorBinding(binder,p);
        var associate=new cn.jualn.miniapp.module.person.model.PersonnelAccounts.BindingChange("ASSOCIATE",Long.toString(accountA),"verified","source-a");
        var linked=bindings.changeMentorBinding(binder,p,associate,key(),initial.etag());
        String original=linked.value().bindingId();assertNotNull(original);
        assertEquals(1,context.getBean(cn.jualn.miniapp.module.person.mapper.ManagedPersonMapper.class).confirmedAdminBinding(original));
        var next=new cn.jualn.miniapp.module.person.model.PersonnelAccounts.BindingChange("ASSOCIATE",Long.toString(accountB),"verified","source-b");
        assertEquals(412,assertThrows(ContractProblemException.class,()->bindings.changeMentorBinding(binder,p,next,key(),initial.etag())).getStatus().value());
        var changed=bindings.changeMentorBinding(binder,p,next,key(),linked.etag());
        assertEquals(p,changed.value().personId());assertNotEquals(original,changed.value().bindingId());
        assertEquals("ENDED",db.queryForObject("SELECT status FROM person_account_binding WHERE id=?",String.class,original));
        var end=new cn.jualn.miniapp.module.person.model.PersonnelAccounts.BindingChange("END",null,"verified","source-end");
        bindings.changeMentorBinding(binder,p,end,key(),changed.etag());
        assertNull(bindings.getMentorBinding(binder,p).value().userId());
        assertEquals("NOT_GRANTED",mentors.get(binder,p).value().qualificationStatus());
    }

    @Test void businessAuthorizationHttpMentorCreationAndAccountAssociation() throws Exception {
        String request=key();
        String body=json.writeValueAsString(new cn.jualn.miniapp.module.person.model.MentorIntake.Create("HttpMentor","Lecturer","College","verified","source"));
        var created=wire("POST","/v1/admin/mentors",body,request,null,"application/json",201);
        String person=created.body().path("personId").asText();assertFalse(person.isBlank());
        assertEquals(person,wire("POST","/v1/admin/mentors",body,request,null,"application/json",201).body().path("personId").asText());
        var found=wire("GET","/v1/admin/mentor-candidates?q=HttpMentor",null,null,null,"application/json",200);
        assertEquals(person,found.body().path("items").get(0).path("personId").asText());
        var initial=wire("GET","/v1/admin/mentors/"+person+"/account-binding",null,null,null,"application/json",200);
        long user=user();
        var options=wire("GET","/v1/admin/mentors/"+person+"/account-options?q="+user,null,null,null,"application/json",200);
        assertEquals(Long.toString(user),options.body().path("items").get(0).path("userId").asText());
        var command=new cn.jualn.miniapp.module.person.model.PersonnelAccounts.BindingChange("ASSOCIATE",Long.toString(user),"verified","source");
        String path="/v1/admin/mentors/"+person+"/account-binding",commandKey=key();
        var linked=wire("POST",path,json.writeValueAsString(command),commandKey,initial.etag(),"application/json",200);
        assertEquals(linked.body().path("bindingId"),wire("POST",path,json.writeValueAsString(command),commandKey,initial.etag(),"application/json",200).body().path("bindingId"));
        wire("POST",path,json.writeValueAsString(new cn.jualn.miniapp.module.person.model.PersonnelAccounts.BindingChange("END",null,"verified","source")),key(),"W/"+linked.etag(),"application/json",400);
        wire("POST",path,"{\"reason\":\"verified\",\"verificationReference\":\"source\"}",key(),linked.etag(),"application/json",400);
        assertEquals(1,context.getBean(cn.jualn.miniapp.module.person.mapper.ManagedPersonMapper.class).confirmedAdminBinding(linked.body().path("bindingId").asText()));
        wire("POST",path,"{\"action\":\"END\",\"personId\":\"forged\",\"reason\":\"verified\",\"verificationReference\":\"source\"}",key(),linked.etag(),"application/json",400);
    }

    String partyOrg(String name) {
        return organizationFacts().createOrganization(1,new cn.jualn.miniapp.module.person.service.facts.ChangePersonOrganization(name,"",null,"checked","source","PARTY_BRANCH"),key()).value().organizationId();
    }
    String partyRegister(long actor,String org,String name) {
        var plans=context.getBean(cn.jualn.miniapp.module.person.service.roster.PartyPersonnelPlans.class);
        var matched=plans.match(actor,org,new cn.jualn.miniapp.module.person.service.roster.PartyPersonnelPlans.MatchRequest(name,null,null,null,null,true,null,null,null,null));
        var req=new cn.jualn.miniapp.module.person.service.roster.PartyPersonnelPlans.Request("MANUAL",List.of(new cn.jualn.miniapp.module.person.service.roster.PartyPersonnelPlans.Item("REGISTER",matched.matchToken(),null,null,null,null)),null);
        var plan=plans.preview(actor,org,req);
        plans.commit(actor,org,plan.planId(),new cn.jualn.miniapp.module.person.service.roster.PartyPersonnelPlans.Confirm("verified","source",plan.planToken()),key());
        return context.getBean(cn.jualn.miniapp.module.person.service.roster.PartyPersonnelDirectory.class).members(actor,org,1,20,name).items().get(0).personId();
    }
    @Test void businessAuthorizationPartyReadAndProfileCannotAddRemoveBindOrEscapeScope() throws Exception {
        var directory=context.getBean(cn.jualn.miniapp.module.person.service.roster.PartyPersonnelDirectory.class);
        var plans=context.getBean(cn.jualn.miniapp.module.person.service.roster.PartyPersonnelPlans.class);
        var roster=context.getBean(cn.jualn.miniapp.module.person.service.roster.PartyRosterImports.class);
        String org=partyOrg("ScopedParty"),other=partyOrg("OtherParty");
        String person=partyRegister(1,org,"ExistingPartyMember");long viewer=user(),editor=user();
        grant(1,viewer,root(),"PARTY_PERSONNEL_READ",new Target("ORGANIZATION",null,org));
        grant(1,editor,root(),"PARTY_PERSONNEL_PROFILE_MAINTAIN",new Target("ORGANIZATION",null,org));
        assertEquals(List.of(org),directory.organizations(viewer,1,100,null,null).items().stream().map(x->x.organizationId()).toList());
        assertTrue(directory.member(viewer,org,person).editableFields().isEmpty());assertFalse(directory.member(viewer,org,person).canRemove());
        assertThrows(ContractProblemException.class,()->directory.members(viewer,other,1,20,null));
        assertThrows(ContractProblemException.class,()->plans.match(viewer,org,new cn.jualn.miniapp.module.person.service.roster.PartyPersonnelPlans.MatchRequest("Forbidden",null,null,null,null,true,null,null,null,null)));
        assertThrows(ContractProblemException.class,()->bindings.getPartyBinding(editor,org,person));
        var current=directory.member(editor,org,person);assertTrue(current.editableFields().contains("realName"));
        var correct=new cn.jualn.miniapp.module.person.service.roster.PartyPersonnelPlans.Request("MANUAL",List.of(new cn.jualn.miniapp.module.person.service.roster.PartyPersonnelPlans.Item("CORRECT",null,person,current.membershipId(),null,Map.of("realName","UpdatedPartyMember"))),null);
        var plan=plans.preview(editor,org,correct);plans.commit(editor,org,plan.planId(),new cn.jualn.miniapp.module.person.service.roster.PartyPersonnelPlans.Confirm("verified","source",plan.planToken()),key());
        assertEquals("UpdatedPartyMember",directory.member(viewer,org,person).realName());
        var remove=new cn.jualn.miniapp.module.person.service.roster.PartyPersonnelPlans.Request("MANUAL",List.of(new cn.jualn.miniapp.module.person.service.roster.PartyPersonnelPlans.Item("REMOVE",null,person,current.membershipId(),null,null)),null);
        assertEquals(403,assertThrows(ContractProblemException.class,()->plans.preview(editor,org,remove)).getStatus().value());
        context.getBean(PersonFoundationTestFixture.TestCatalog.class).confirmed=true;
        long before=count("person_profile");
        assertEquals(403,assertThrows(ContractProblemException.class,()->importRoster(roster,editor,org,"ImportMustNotAdd",key(),"Class")).getStatus().value());
        assertEquals(before,count("person_profile"));

        context.getBean(cn.jualn.miniapp.module.person.service.facts.PersonMembershipFacts.class).changeLocalMembership(1,person,other,new LocalMembership.LocalMemberChange(LocalMembership.LocalMemberKind.JOIN,"verified","source"),key(),context.getBean(cn.jualn.miniapp.module.person.service.facts.PersonMembershipFacts.class).localMembership(1,person,other).etag());
        assertTrue(directory.member(editor,org,person).editableFields().isEmpty());
    }
    @Test void businessAuthorizationPartyAddTransferAndBindingAreIndependent() throws Exception {
        var directory=context.getBean(cn.jualn.miniapp.module.person.service.roster.PartyPersonnelDirectory.class);
        var plans=context.getBean(cn.jualn.miniapp.module.person.service.roster.PartyPersonnelPlans.class);
        String org=partyOrg("AddParty"),destination=partyOrg("DestinationParty");long adder=user(),binder=user();
        grant(1,adder,root(),"PARTY_PERSONNEL_ADD",new Target("ORGANIZATION",null,org));
        String person=partyRegister(adder,org,"AddedPartyMember");
        assertTrue(directory.member(adder,org,person).editableFields().isEmpty());
        grant(1,binder,root(),"PARTY_PERSONNEL_BINDING_MANAGE",new Target("ORGANIZATION",null,org));
        assertTrue(directory.member(binder,org,person).allowedOperations().contains("MANAGE_BINDING"));
        assertThrows(ContractProblemException.class,()->bindings.getPartyBinding(binder,destination,person));
        long account=user();var before=bindings.getPartyBinding(binder,org,person);
        assertEquals(Long.toString(account),directory.accounts(binder,org,person,Long.toString(account),1,8).items().get(0).userId());
        var cmd=new cn.jualn.miniapp.module.person.model.PersonnelAccounts.BindingChange("ASSOCIATE",Long.toString(account),"verified","source");String intent=key();
        var linked=bindings.changePartyBinding(binder,org,person,cmd,intent,before.etag());
        assertEquals(linked.value(),bindings.changePartyBinding(binder,org,person,cmd,intent,before.etag()).value());
        assertEquals(1,context.getBean(cn.jualn.miniapp.module.person.mapper.ManagedPersonMapper.class).confirmedAdminBinding(linked.value().bindingId()));
        var end=new cn.jualn.miniapp.module.person.model.PersonnelAccounts.BindingChange("END",null,"verified","source");
        assertEquals(412,assertThrows(ContractProblemException.class,()->bindings.changePartyBinding(binder,org,person,end,key(),before.etag())).getStatus().value());
        bindings.changePartyBinding(binder,org,person,end,key(),linked.etag());assertNull(bindings.getPartyBinding(binder,org,person).value().userId());
        assertEquals(person,directory.member(adder,org,person).personId());
        var member=directory.member(adder,org,person);
        grant(1,adder,root(),"PARTY_PERSONNEL_ADD",new Target("ORGANIZATION",null,destination));
        var transfer=new cn.jualn.miniapp.module.person.service.roster.PartyPersonnelPlans.Request("MANUAL",List.of(new cn.jualn.miniapp.module.person.service.roster.PartyPersonnelPlans.Item("TRANSFER",null,person,member.membershipId(),destination,null)),null);
        assertEquals(403,assertThrows(ContractProblemException.class,()->plans.preview(adder,org,transfer)).getStatus().value());
        grant(1,adder,root(),"PARTY_PERSONNEL_REMOVE",new Target("ORGANIZATION",null,org));
        var plan=plans.preview(adder,org,transfer);plans.commit(adder,org,plan.planId(),new cn.jualn.miniapp.module.person.service.roster.PartyPersonnelPlans.Confirm("verified","source",plan.planToken()),key());
        assertThrows(ContractProblemException.class,()->directory.member(binder,org,person));
        assertThrows(ContractProblemException.class,()->bindings.getPartyBinding(binder,org,person));
        assertEquals(person,directory.member(adder,destination,person).personId());
    }
    @Test void businessAuthorizationPartyHttpUsesStringAccountIdsAndTrustedBinding() throws Exception {
        String org=partyOrg("HttpParty"),person=partyRegister(1,org,"HttpPartyMember");
        String base="/v1/admin/party-personnel/organizations/"+org+"/members/"+person;
        var member=wire("GET",base,null,null,null,"application/json",200);assertTrue(member.body().path("allowedOperations").toString().contains("MANAGE_BINDING"));
        long account=user();
        var options=wire("GET",base+"/account-options?q="+account,null,null,null,"application/json",200);
        assertTrue(options.body().path("items").get(0).path("userId").isTextual());
        var initial=wire("GET",base+"/account-binding",null,null,null,"application/json",200);
        var cmd=new cn.jualn.miniapp.module.person.model.PersonnelAccounts.BindingChange("ASSOCIATE",Long.toString(account),"verified","source");
        String body=json.writeValueAsString(cmd),intent=key();
        var linked=wire("POST",base+"/account-binding",body,intent,initial.etag(),"application/json",200);
        assertEquals(Long.toString(account),linked.body().path("userId").asText());
        assertEquals(linked.body().path("bindingId"),wire("POST",base+"/account-binding",body,intent,initial.etag(),"application/json",200).body().path("bindingId"));
        wire("POST",base+"/account-binding",body,key(),null,"application/json",428);
        wire("POST",base+"/account-binding",body,key(),"W/"+linked.etag(),"application/json",400);
    }

    PersonnelWorkbook partyWorkbook(long actor,String org,String name,String number) throws Exception {
        var roster=context.getBean(cn.jualn.miniapp.module.person.service.roster.PartyRosterImports.class);
        byte[] bytes;
        try(var workbook=new org.apache.poi.xssf.usermodel.XSSFWorkbook();var out=new java.io.ByteArrayOutputStream()) {
            var sheet=workbook.createSheet("source");var header=sheet.createRow(0);var row=sheet.createRow(1);
            String[] titles={"name","number","major","stage"},values={name,number,"Class","activist"};
            for(int i=0;i<4;i++){header.createCell(i).setCellValue(titles[i]);row.createCell(i).setCellValue(values[i]);}
            workbook.write(out);bytes=out.toByteArray();
        }
        var uploaded=context.getBean(cn.jualn.miniapp.module.person.service.roster.RosterUploadService.class).upload(actor,org,"verified source","source.xlsx","application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",bytes,key());
        var mapping=new cn.jualn.miniapp.module.person.model.roster.RosterWorkbookModels.Mapping(0,1,new cn.jualn.miniapp.module.person.model.roster.RosterWorkbookModels.Columns(1,2,3,4),List.of(new cn.jualn.miniapp.module.person.model.roster.RosterWorkbookModels.StageValue("activist","PARTY_ACTIVIST")));
        var mapped=roster.map(actor,uploaded.value().importId(),mapping,key(),uploaded.etag());
        var rows=roster.rows(actor,uploaded.value().importId(),1,20,"FULL_REVIEW");
        return new PersonnelWorkbook(uploaded.value().importId(),rows.value().planId(),mapped.value().version(),List.of(),new cn.jualn.miniapp.module.person.model.roster.RosterImportCommand.ReviewDecision(List.of()),List.of(),List.of());
    }
    @Test void businessAuthorizationPartyFullReviewCannotRemoveWithoutRemoveOrCreateWithoutAdd() throws Exception {
        var roster=context.getBean(cn.jualn.miniapp.module.person.service.roster.PartyRosterImports.class);
        var directory=context.getBean(cn.jualn.miniapp.module.person.service.roster.PartyPersonnelDirectory.class);
        var plans=context.getBean(cn.jualn.miniapp.module.person.service.roster.PartyPersonnelPlans.class);

        context.getBean(PersonFoundationTestFixture.TestCatalog.class).confirmed=true;
        String org=partyOrg("FullReviewParty"),number="001"+user(),otherNumber="002"+user();
        importRoster(roster,org,"ReviewIncluded",number,"Class");importRoster(roster,org,"ReviewMissing",otherNumber,"Class");
        long verifier=user(),binder=user(),adder=user();
        grant(1,verifier,root(),"PARTY_PERSONNEL_ROSTER_VERIFY",new Target("ORGANIZATION",null,org));
        grant(1,binder,root(),"PARTY_PERSONNEL_BINDING_MANAGE",new Target("ORGANIZATION",null,org));
        grant(1,adder,root(),"PARTY_PERSONNEL_ADD",new Target("ORGANIZATION",null,org));
        assertEquals(403,assertThrows(ContractProblemException.class,()->partyWorkbook(binder,org,"ReviewIncluded",number)).getStatus().value());
        var workbook=partyWorkbook(verifier,org,"ReviewIncluded",number);
        var missing=directory.members(verifier,org,1,20,"ReviewMissing").items().get(0);
        var removal=new PersonnelWorkbook(workbook.importId(),workbook.parsedPlanId(),workbook.version(),List.of(),new cn.jualn.miniapp.module.person.model.roster.RosterImportCommand.ReviewDecision(List.of(new cn.jualn.miniapp.module.person.model.roster.RosterImportCommand.MissingMemberDecision(missing.membershipId(),"REMOVE",null))),List.of(),List.of());
        assertEquals(403,assertThrows(ContractProblemException.class,()->plans.preview(verifier,org,new cn.jualn.miniapp.module.person.service.roster.PartyPersonnelPlans.Request("FULL_REVIEW",null,removal))).getStatus().value());
        var retain=new PersonnelWorkbook(workbook.importId(),workbook.parsedPlanId(),workbook.version(),List.of(),new cn.jualn.miniapp.module.person.model.roster.RosterImportCommand.ReviewDecision(List.of(new cn.jualn.miniapp.module.person.model.roster.RosterImportCommand.MissingMemberDecision(missing.membershipId(),"RETAIN","verified present"))),List.of(),List.of());
        var plan=plans.preview(verifier,org,new cn.jualn.miniapp.module.person.service.roster.PartyPersonnelPlans.Request("FULL_REVIEW",null,retain));
        plans.commit(verifier,org,plan.planId(),new cn.jualn.miniapp.module.person.service.roster.PartyPersonnelPlans.Confirm("verified","source",plan.planToken()),key());
        assertEquals("COMPLETE",context.getBean(cn.jualn.miniapp.module.person.service.facts.RosterCompletenessGovernance.class).rosterCompleteness(verifier,org).value().status());
        assertEquals(2,directory.members(verifier,org,1,20,null).totalItems());
        var unauthorizedReview=partyWorkbook(adder,org,"ReviewIncluded",number);
        assertEquals(403,assertThrows(ContractProblemException.class,()->plans.preview(adder,org,new cn.jualn.miniapp.module.person.service.roster.PartyPersonnelPlans.Request("FULL_REVIEW",null,unauthorizedReview))).getStatus().value());
        assertEquals(403,assertThrows(ContractProblemException.class,()->importRoster(roster,verifier,org,"VerifyMustNotAdd","003"+user(),"Class")).getStatus().value());
        assertEquals(2,directory.members(verifier,org,1,20,null).totalItems());
    }

    void sessionActor(long actor){
        var storage=mock(cn.dev33.satoken.context.model.SaStorage.class);Map<String,Object> state=new HashMap<>();
        when(storage.get(anyString())).thenAnswer(i->state.get(i.getArgument(0)));when(storage.set(anyString(),any())).thenAnswer(i->{state.put(i.getArgument(0),i.getArgument(1));return storage;});when(storage.delete(anyString())).thenAnswer(i->{state.remove(i.getArgument(0));return storage;});
        cn.dev33.satoken.SaManager.getSaTokenContext().setContext(mock(cn.dev33.satoken.context.model.SaRequest.class),mock(cn.dev33.satoken.context.model.SaResponse.class),storage);AdminStpUtil.STP_LOGIC.switchTo(actor);
    }
}
