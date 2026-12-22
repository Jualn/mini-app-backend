package cn.jualn.miniapp.module.article;

import cn.dev33.satoken.SaManager;
import cn.jualn.miniapp.common.context.UserContext;
import cn.jualn.miniapp.common.exception.*;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.common.web.StrongEtag;
import cn.jualn.miniapp.module.article.api.ArticleSafetyChecks;
import cn.jualn.miniapp.module.article.mapper.ArticleMapper;
import cn.jualn.miniapp.module.article.model.ArticleDetail;
import cn.jualn.miniapp.module.article.service.access.ArticleAuthorization;
import cn.jualn.miniapp.module.article.service.access.ArticleOrganizationPolicy;
import cn.jualn.miniapp.module.article.service.interaction.ArticleInteractions;
import cn.jualn.miniapp.module.article.service.management.ArticleAdminQueries;
import cn.jualn.miniapp.module.article.service.management.ArticleManagement;
import cn.jualn.miniapp.module.article.service.management.SaveArticleCommand;
import cn.jualn.miniapp.module.article.service.read.ArticleQueries;
import cn.jualn.miniapp.module.article.service.taxonomy.ArticleTaxonomy;
import cn.jualn.miniapp.module.article.service.taxonomy.SaveCategoryCommand;
import cn.jualn.miniapp.module.article.web.ArticleController;
import cn.jualn.miniapp.module.article.web.ArticleConverter;
import cn.jualn.miniapp.module.article.web.management.*;
import cn.jualn.miniapp.module.article.web.management.AdminArticleController;
import cn.jualn.miniapp.module.article.web.management.ArticleOrganizationController;
import cn.jualn.miniapp.module.authorization.mapper.RbacMapper;
import cn.jualn.miniapp.module.authorization.mapper.UnifiedMapper;
import cn.jualn.miniapp.module.authorization.model.UnifiedModels;
import cn.jualn.miniapp.module.authorization.service.access.DutyCapabilityQueries;
import cn.jualn.miniapp.module.authorization.service.access.RbacAuthorizationReader;
import cn.jualn.miniapp.module.authorization.service.access.TransactionalAuthorization;
import cn.jualn.miniapp.module.authorization.service.catalog.RbacCatalog;
import cn.jualn.miniapp.module.authorization.service.catalog.UnifiedDutyCatalog;
import cn.jualn.miniapp.module.authorization.service.duty.UnifiedDutyReader;
import cn.jualn.miniapp.module.authorization.service.governance.UnifiedAuthorizationQueries;
import cn.jualn.miniapp.module.authorization.service.governance.UnifiedAuthorizationService;
import cn.jualn.miniapp.module.authorization.service.root.AuthorizationTestRoot;
import cn.jualn.miniapp.module.authorization.support.AuthorizationPermissions;
import cn.jualn.miniapp.module.person.mapper.*;
import cn.jualn.miniapp.module.person.service.access.PersonAuthorityGate;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.person.service.facts.PersonCatalog;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import javax.sql.DataSource;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mybatis.spring.mapper.MapperFactoryBean;
import org.springframework.context.annotation.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Real MySQL, unified preview/commit, provenance Reader, Article Writer, audit and MVC.
 * Admin session, text/media safety, COS, notifications and Redis are explicit test doubles. */
@EnabledIfSystemProperty(named="event.test.jdbcUrl",matches="jdbc:mysql://127[.]0[.]0[.]1:[0-9]+/article_contract_test")
class ArticleOrganizationDatabaseTest {
 static final List<Map<String,Object>> evidence=new ArrayList<>();
 static final AtomicLong ids=new AtomicLong(System.currentTimeMillis());
 AnnotationConfigApplicationContext context;JdbcTemplate db;ArticleQueries articles; ArticleInteractions interactions; ArticleAdminQueries adminQueries; ArticleManagement articleAdmin; ArticleTaxonomy taxonomy;UnifiedAuthorizationService unified;UnifiedAuthorizationQueries unifiedQueries;DutyCapabilityQueries dutyQueries;
 ArticleOrganizationPolicy policy;ArticleSafetyChecks safety;MockMvc mvc;long root,editor;String a,b,rootAssignment;long category;
 @BeforeEach void start() throws Exception {
  context=new AnnotationConfigApplicationContext(Config.class);db=new JdbcTemplate(context.getBean(DataSource.class));articles=context.getBean(ArticleQueries.class); interactions=context.getBean(ArticleInteractions.class); adminQueries=context.getBean(ArticleAdminQueries.class); articleAdmin=context.getBean(ArticleManagement.class); taxonomy=context.getBean(ArticleTaxonomy.class);
  unified=context.getBean(UnifiedAuthorizationService.class);unifiedQueries=context.getBean(UnifiedAuthorizationQueries.class);dutyQueries=context.getBean(DutyCapabilityQueries.class);policy=context.getBean("realPolicy",ArticleOrganizationPolicy.class);safety=context.getBean(ArticleSafetyChecks.class);


  db.update("DELETE FROM article_publisher_migration_evidence");db.update("DELETE FROM article_organization_audit");db.update("DELETE FROM article_publisher_organization_mapping");db.update("DELETE FROM event_attachment_link WHERE target_type=8");db.update("DELETE FROM article");db.update("DELETE FROM article_category WHERE parent_id IS NOT NULL");db.update("DELETE FROM article_category WHERE scene_codes IS NULL OR JSON_LENGTH(scene_codes)=0"); db.update("UPDATE article_category SET enabled=TRUE");db.update("DELETE FROM article_publisher");
  initializeRoot();editor=user();a=org("Same name");b=org("Same name");
  db.update("INSERT INTO article_category(name,display_order,enabled,created_by,updated_by,created_at,updated_at) VALUES(?,0,1,?,?,NOW(6),NOW(6))",UUID.randomUUID().toString(),root,root);
  category=db.queryForObject("SELECT MAX(id) FROM article_category",Long.class);
  var storage=mock(cn.dev33.satoken.context.model.SaStorage.class);Map<String,Object> values=new HashMap<>();
  when(storage.get(anyString())).thenAnswer(i->values.get(i.getArgument(0)));when(storage.set(anyString(),any())).thenAnswer(i->{values.put(i.getArgument(0),i.getArgument(1));return storage;});when(storage.delete(anyString())).thenAnswer(i->{values.remove(i.getArgument(0));return storage;});
  SaManager.getSaTokenContext().setContext(mock(cn.dev33.satoken.context.model.SaRequest.class),mock(cn.dev33.satoken.context.model.SaResponse.class),storage);use(editor);
  var json=new ObjectMapper().addMixIn(org.springframework.http.ProblemDetail.class,org.springframework.http.converter.json.ProblemDetailJacksonMixin.class);
  mvc=MockMvcBuilders.standaloneSetup(new AdminArticleController(articleAdmin,adminQueries,new ArticleConverter()),new ArticleController(articles,taxonomy,new ArticleConverter()),new ArticleOrganizationController(policy))
   .setControllerAdvice(new GlobalExceptionHandler()).setMessageConverters(new MappingJackson2HttpMessageConverter(json)).build();
 }
 @AfterEach void close() throws Exception {UserContext.clear();SaManager.getSaTokenContext().clearContext();context.close();java.nio.file.Files.createDirectories(java.nio.file.Path.of("target"));new ObjectMapper().writerWithDefaultPrettyPrinter().writeValue(java.nio.file.Path.of("target/article-org-http-responses.json").toFile(),evidence);}
 void record(String schema,org.springframework.mock.web.MockHttpServletResponse response)throws Exception {evidence.add(Map.of("schema",schema,"status",response.getStatus(),"body",new ObjectMapper().readTree(response.getContentAsByteArray())));}
 long user(){long id=ids.incrementAndGet();db.update("INSERT INTO user_profile(id,openid,status) VALUES(?,?,1)",id,"article-org-"+id);db.update("INSERT INTO rbac_authorization_authority(user_id,version,updated_at) VALUES(?,?,UTC_TIMESTAMP(6))",id,key());return id;}
 String key(){return UUID.randomUUID().toString();}
 void initializeRoot() throws Exception {
  var roots=db.queryForList("SELECT a.user_id FROM rbac_user_role_assignment a JOIN user_profile u ON u.id=a.user_id WHERE a.role_code='ROOT' AND a.revoked_at IS NULL AND u.openid LIKE 'article-org-%'",Long.class);
  if(roots.isEmpty()) {
   root=user();
   AuthorizationTestRoot.bootstrap(System.getProperty("event.test.jdbcUrl"),context.getBean(DataSource.class),root);
  } else {
   assertEquals(1,roots.size());root=roots.get(0);
  }
  rootAssignment=db.queryForObject("SELECT id FROM rbac_user_role_assignment WHERE user_id=? AND role_code='ROOT' AND revoked_at IS NULL",String.class,root);
 }
 String assignment(long user,String role,String namespace){String id=key();db.update("INSERT INTO rbac_user_role_assignment(id,user_id,role_code,namespace,granted_at,version,grant_change_id) VALUES(?,?,?,?,UTC_TIMESTAMP(6)-INTERVAL 5 SECOND,?,?)",id,user,role,namespace,key(),key());return id;}
 String org(String name){String id=key(),event=key();db.update("INSERT INTO person_foundation_event(id,aggregate_type,aggregate_id,aggregate_version,operation,after_json,operator_user_id,recorded_at,reason,verification_reference,source,receipt_id) VALUES(?,'ORGANIZATION',?,1,'createPersonOrganization','{}',?,UTC_TIMESTAMP(6),'synthetic','test-only','LOCAL_MANUAL',?)",event,id,root,key());db.update("INSERT INTO person_organization(id,name,description,status,revision,created_at,updated_at,last_change_id) VALUES(?,?,'','ACTIVE',1,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6),?)",id,name,event);return id;}
 UnifiedModels.Selection selection(String duty,String org){return new UnifiedModels.Selection(duty,new UnifiedModels.Target("ORGANIZATION",null,org),"2099-01-01T00:00:00Z",null);}
 UnifiedModels.Receipt grant(long user,String duty,String org){return grantBy(root,user,selection(duty,org),rootAssignment);}
 UnifiedModels.Receipt grantBy(long actor,long user,UnifiedModels.Selection selection,String authority){var intent=new UnifiedModels.Intent("GRANT",Long.toString(user),List.of(selection),authority,null,null,"Synthetic approved duty");var preview=unified.preview(actor,intent,key());return unified.commit(actor,new UnifiedModels.Commit(preview.previewId(),intent),key());}
 void revoke(String source,String id){var intent=new UnifiedModels.Intent("REVOKE",null,null,null,source,id,"Synthetic withdrawal");var p=unified.preview(root,intent,key());unified.commit(root,new UnifiedModels.Commit(p.previewId(),intent),key());}
 void use(long actor){AdminStpUtil.STP_LOGIC.switchTo(actor);UserContext.setUserId(actor);}
 SaveArticleCommand command(String org){var body=new ObjectMapper().createObjectNode().put("format","ARTICLE_RICH_TEXT").put("version",1);body.putArray("nodes").addObject().put("type","PARAGRAPH").putArray("runs").addObject().put("text","Article body");return new SaveArticleCommand("Article","",category,null,null,body,true,org);}
 String tag(ArticleDetail row){return StrongEtag.of("article",row.id(),row.revision());}
 ArticleDetail live(String org){var row=articleAdmin.create(command(org));return articleAdmin.publish(row.id(),tag(row));}
 void problem(String type,org.junit.jupiter.api.function.Executable action){assertEquals("/problems/"+type,assertThrows(ContractProblemException.class,action).getType());}

 @Test void firstCreateWithoutPublisherAndExactOrganizationFiltering() throws Exception {
  assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM article_publisher",Integer.class));
  use(root);assertNotNull(taxonomy.createCategory(new SaveCategoryCommand("No Publisher needed "+key(),0,true)).id());use(editor);
  grant(editor,"ARTICLE_EDIT",a);grant(editor,"ARTICLE_PUBLISH",a);
  var draft=articleAdmin.create(command(a));
  assertEquals(editor,db.queryForObject("SELECT actor FROM article_organization_audit WHERE article_id=?",Long.class,draft.id()));
  assertEquals("ARTICLE_EDIT",db.queryForObject("SELECT JSON_UNQUOTE(JSON_EXTRACT(authorization_sources,'$[0].dutyCode')) FROM article_organization_audit WHERE article_id=?",String.class,draft.id()));
  assertEquals(a,draft.publisherOrgId());assertNull(draft.publisherId());assertNull(draft.publisherNameSnapshot());
  record("ArticleAdminDetail",mvc.perform(get("/v1/admin/articles/"+draft.id())).andExpect(status().isOk()).andExpect(jsonPath("$.publisherOrgId").value(a)).andExpect(jsonPath("$.publisherId").doesNotExist()).andReturn().getResponse());
  record("ArticlePublisherOrganizationPage",mvc.perform(get("/v1/admin/article-publisher-organizations")).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].organizationId").value(a)).andReturn().getResponse());
  problem("not-found",()->articleAdmin.create(command(b)));
  mvc.perform(get("/v1/admin/articles").param("publisherOrgId",b)).andExpect(status().isNotFound());
  mvc.perform(get("/v1/admin/articles").param("publisherOrgId",a).param("publisherId","1")).andExpect(status().isBadRequest());
  grant(editor,"ARTICLE_EDIT",b);grant(editor,"ARTICLE_PUBLISH",b);var second=articleAdmin.create(command(b));
  var published=articleAdmin.publish(draft.id(),tag(draft));
  record("ArticleDetail",mvc.perform(get("/v1/articles/"+published.id())).andExpect(status().isOk()).andExpect(jsonPath("$.publisherNameSnapshot").value("Same name")).andExpect(jsonPath("$.publisher").doesNotExist()).andReturn().getResponse());
  record("ArticlePage",mvc.perform(get("/v1/articles")).andExpect(status().isOk()).andReturn().getResponse());
  record("ArticleAdminPage",mvc.perform(get("/v1/admin/articles")).andExpect(status().isOk()).andReturn().getResponse());
  assertEquals(2,policy.candidates(50,null).items().size());var filtered=adminQueries.listAdmin(1,20,null,null,null,null,a,null,"-updatedAt");
  assertEquals(1,filtered.totalItems());
  assertEquals(a,filtered.items().get(0).publisherOrgId());
  assertEquals("Same name",filtered.items().get(0).publisherNameSnapshot());
  assertTrue(db.queryForObject("SELECT COUNT(*) FROM article_organization_audit WHERE article_id IN (?,?)",Integer.class,draft.id(),second.id())>=2);
 }
 @Test void rootManagesAllOrganizationsWithoutSelfGrantButStillChecksStateAndRevocation() throws Exception {
  use(root);
  assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM person_business_scope WHERE grantee_user_id=?",Integer.class,root));
  var available=new HashSet<String>();String next=null;
  do {var page=policy.candidates(50,next);page.items().forEach(c->available.add(c.organizationId()));next=page.nextCursor();}while(next!=null);
  assertTrue(available.contains(a));assertTrue(available.contains(b));
  assertTrue(dutyQueries.dutySummary(root,List.of("ARTICLE_EDIT","ARTICLE_PUBLISH")).items().stream().allMatch(i->i.effective()));
  assertTrue(unifiedQueries.effective(root,root,50,null).items().isEmpty());
  var first=articleAdmin.create(command(a));var second=articleAdmin.create(command(b));
  assertEquals(2,adminQueries.listAdmin(1,20,null,null,null,null,null,null,"-updatedAt").totalItems());
  var live=articleAdmin.publish(first.id(),tag(first));assertEquals("Same name",live.publisherNameSnapshot());
  assertEquals(rootAssignment,db.queryForObject("SELECT JSON_UNQUOTE(JSON_EXTRACT(authorization_sources,'$[0].rootAssignmentId')) FROM article_organization_audit WHERE article_id=? AND operation='PUBLISH'",String.class,first.id()));
  db.update("UPDATE person_organization SET status='INACTIVE' WHERE id=?",b);
  problem("article-publisher-organization-inactive",()->articleAdmin.publish(second.id(),tag(second)));
  var savedVersion=db.queryForObject("SELECT version FROM rbac_user_role_assignment WHERE id=?",String.class,rootAssignment);
  try {
   db.update("UPDATE rbac_user_role_assignment SET revoked_at=UTC_TIMESTAMP(6),revoke_change_id=?,version=? WHERE id=?",key(),key(),rootAssignment);
   mvc.perform(get("/v1/admin/articles/"+first.id())).andExpect(status().isForbidden());
   assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM person_business_scope WHERE grantee_user_id=?",Integer.class,root));
  } finally {
   // Restore the deliberate fixture corruption; subsequent cases share the formally bootstrapped ROOT.
   db.update("UPDATE rbac_user_role_assignment SET revoked_at=NULL,revoke_change_id=NULL,version=? WHERE id=?",savedVersion,rootAssignment);
  }
 }
 @Test void wireRejectsForgedSignatureAndNamespaceConfusion() throws Exception {
  grant(editor,"ARTICLE_EDIT",a);
  var json=new ObjectMapper();var request=(com.fasterxml.jackson.databind.node.ObjectNode)json.valueToTree(command(a));request.remove(List.of("publisherId","coverAttachmentId"));request.put("categoryId",Long.toString(category));
  var forged=request.deepCopy().put("publisherNameSnapshot","Forged");mvc.perform(post("/v1/admin/articles").contentType("application/json").content(forged.toString())).andExpect(status().isBadRequest());
  for(var invalid:List.of(request.deepCopy().putNull("publisherOrgId"),request.deepCopy().put("publisherOrgId",1)))mvc.perform(post("/v1/admin/articles").contentType("application/json").content(invalid.toString())).andExpect(status().isBadRequest());
  mvc.perform(post("/v1/admin/articles").contentType("application/json").content(request.toString())).andExpect(status().isCreated()).andExpect(jsonPath("$.publisherOrgId").value(a));
  var invalidTarget=new UnifiedModels.Selection("ARTICLE_EDIT",new UnifiedModels.Target("PLATFORM",null,null),"2099-01-01T00:00:00Z",null);
  assertThrows(ContractProblemException.class,()->grantBy(root,user(),invalidTarget,rootAssignment));
 }
 @Test void snapshotsFreezeOnPublishChangeAndRepublishOnly() {
  for(String org:List.of(a,b)){grant(editor,"ARTICLE_EDIT",org);grant(editor,"ARTICLE_PUBLISH",org);}
  var row=live(a);assertEquals("Same name",row.publisherNameSnapshot());var firstPublished=row.publishedAt();
  db.update("UPDATE person_organization SET name='Renamed' WHERE id=?",a);
  var edited=articleAdmin.replace(row.id(),command(a),tag(row));assertEquals("Same name",edited.publisherNameSnapshot());
  var hidden=articleAdmin.unpublish(row.id(),tag(edited));assertEquals("Same name",hidden.publisherNameSnapshot());
  var again=articleAdmin.publish(row.id(),tag(hidden));assertEquals("Renamed",again.publisherNameSnapshot());assertEquals(firstPublished,again.publishedAt());
  db.update("UPDATE person_organization SET name='Organization B' WHERE id=?",b);
  var moved=articleAdmin.replace(row.id(),command(b),tag(again));assertEquals(b,moved.publisherOrgId());assertEquals("Organization B",moved.publisherNameSnapshot());assertEquals(firstPublished,moved.publishedAt());
  assertEquals("Organization B",articles.getPublic(row.id()).publisherNameSnapshot());
 }
 @Test void sourceAndDestinationBothNeedEditAndPublishSources() {
  grant(editor,"ARTICLE_EDIT",a);grant(editor,"ARTICLE_PUBLISH",a);var row=live(a);
  problem("not-found",()->articleAdmin.replace(row.id(),command(b),tag(row)));
  grant(editor,"ARTICLE_EDIT",b);problem("not-found",()->articleAdmin.replace(row.id(),command(b),tag(row)));
  assertEquals(a,adminQueries.getAdmin(row.id()).publisherOrgId());assertEquals(row.revision(),adminQueries.getAdmin(row.id()).revision());
  grant(editor,"ARTICLE_PUBLISH",b);assertEquals(b,articleAdmin.replace(row.id(),command(b),tag(row)).publisherOrgId());
 }
 @Test void globalRoleStaysScopedWhileRootNeedsNoSelfGrant() {
  assignment(editor,"CONTENT_EDITOR","ARTICLE");assertTrue(policy.candidates(20,null).items().isEmpty());
  problem("no-authorized-publisher-organization",()->articleAdmin.create(command(a)));
  use(root);assertFalse(policy.candidates(20,null).items().isEmpty());assertEquals(a,articleAdmin.create(command(a)).publisherOrgId());
  assertThrows(ContractProblemException.class,()->grantBy(root,root,selection("ARTICLE_EDIT",a),rootAssignment));
 }
 @Test void revokedDelegationDoesNotKillIndependentSourceAndCursorChanges() {
  long manager=user();var selected=selection("ARTICLE_EDIT",a);
  var authority=unified.grantAuthority(root,new UnifiedModels.AuthorityRequest(Long.toString(manager),List.of(selected),"INDEPENDENT_APPROVAL",selected.expiresAt(),"Synthetic limited delegation"),key());
  grantBy(manager,editor,selected,authority.authorityId());var independent=grant(editor,"ARTICLE_EDIT",a);grant(editor,"ARTICLE_EDIT",b);
  var page=policy.candidates(1,null);assertNotNull(page.nextCursor());
  revoke("DELEGATION_AUTHORITY",authority.authorityId());assertNotNull(articleAdmin.create(command(a)));
  problem("invalid-cursor",()->policy.candidates(1,page.nextCursor()));
  revoke("SCOPE",independent.scopeGrantIds().get(0));problem("not-found",()->articleAdmin.create(command(a)));
 }
 @Test void inactiveOrganizationDoesNotUnpublishHistoryAndCanBeWithdrawn() {
  grant(editor,"ARTICLE_EDIT",a);grant(editor,"ARTICLE_PUBLISH",a);var row=live(a);
  db.update("UPDATE person_organization SET status='INACTIVE' WHERE id=?",a);
  assertEquals("Same name",articles.getPublic(row.id()).publisherNameSnapshot());assertTrue(policy.candidates(20,null).items().isEmpty());
  problem("article-publisher-organization-inactive",()->articleAdmin.create(command(a)));
  problem("article-publisher-organization-inactive",()->articleAdmin.replace(row.id(),command(a),tag(row)));
  var hidden=articleAdmin.unpublish(row.id(),tag(row));assertEquals("Same name",hidden.publisherNameSnapshot());
  problem("article-publisher-organization-inactive",()->articleAdmin.publish(row.id(),tag(hidden)));
 }
 @Test void revokedAfterSafetyAndAuditFailureBothRollbackContent() {
  var edit=grant(editor,"ARTICLE_EDIT",a);grant(editor,"ARTICLE_PUBLISH",a);var draft=articleAdmin.create(command(a));
  doAnswer(call->{revoke("SCOPE",edit.scopeGrantIds().get(0));return null;}).when(safety).text(eq(editor),anyString());
  // Publishing needs the independent publish source, not an edit source.
  var row=articleAdmin.publish(draft.id(),tag(draft));assertEquals("PUBLISHED",row.publishStatus());
  reset(safety);grant(editor,"ARTICLE_EDIT",a);
  db.execute("CREATE TRIGGER article_org_audit_failure BEFORE INSERT ON article_organization_audit FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='synthetic audit unavailable'");
  try {assertThrows(RuntimeException.class,()->articleAdmin.replace(row.id(),command(a),tag(row)));}
  finally {db.execute("DROP TRIGGER article_org_audit_failure");}
  assertEquals(row.revision(),adminQueries.getAdmin(row.id()).revision());
 }
 @Test void unknownSourceCannotBecomeAnEmptyCandidateOrSuccessfulWrite() throws Exception {
  grant(editor,"ARTICLE_EDIT",a);
  db.update("DELETE FROM rbac_authorization_authority WHERE user_id=?",editor);
  problem("article-organization-authorization-unavailable",()->policy.candidates(20,null));
  problem("article-organization-authorization-unavailable",()->articleAdmin.create(command(a)));
  assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM article",Integer.class));
 }
 @Test void publicationRejectsRevocationAndRenameBetweenSafetyAndCommit() {
  grant(editor,"ARTICLE_EDIT",a);var publish=grant(editor,"ARTICLE_PUBLISH",a);var draft=articleAdmin.create(command(a));
  doAnswer(call->{revoke("SCOPE",publish.scopeGrantIds().get(0));return null;}).when(safety).text(eq(editor),anyString());
  assertThrows(ContractProblemException.class,()->articleAdmin.publish(draft.id(),tag(draft)));assertEquals("DRAFT",adminQueries.getAdmin(draft.id()).publishStatus());
  reset(safety);grant(editor,"ARTICLE_PUBLISH",a);
  doAnswer(call->{db.update("UPDATE person_organization SET name='Race rename' WHERE id=?",a);return null;}).when(safety).text(eq(editor),anyString());
  problem("article-organization-authorization-unavailable",()->articleAdmin.publish(draft.id(),tag(draft)));assertEquals(draft.revision(),adminQueries.getAdmin(draft.id()).revision());
 }
 @Test void legacyUnmappedReadAndWriteAndRequestNamespacesRemainDistinct() throws Exception {
  grant(editor,"ARTICLE_EDIT",a);grant(editor,"ARTICLE_PUBLISH",a);
  db.update("INSERT INTO article_publisher VALUES(?, 'Legacy label',1,?,NOW(6))",editor,editor);
  db.update("INSERT INTO article(title,summary,body,plain_text,category_id,publisher_id,publish_status,created_by,updated_by,created_at,updated_at,published_at,last_published_at) VALUES('Legacy','',?,'Article body',?,?,'PUBLISHED',?,?,NOW(6),NOW(6),NOW(6),NOW(6))",command(a).body().toString(),category,editor,editor,editor);
  long id=db.queryForObject("SELECT MAX(id) FROM article",Long.class);assertEquals("Legacy label",articles.getPublic(id).publisher().displayName());
  record("ArticleDetail",mvc.perform(get("/v1/articles/"+id)).andExpect(status().isOk()).andExpect(jsonPath("$.publisher.displayName").value("Legacy label")).andReturn().getResponse());
  record("ArticleAdminDetail",mvc.perform(get("/v1/admin/articles/"+id)).andExpect(status().isOk()).andReturn().getResponse());
  problem("article-publisher-migration-required",()->articleAdmin.replace(id,command(a),StrongEtag.of("article",id,1L)));
  assertNull(adminQueries.getAdmin(id).publisherOrgId());assertEquals(editor,adminQueries.getAdmin(id).publisherId());
  var json=new ObjectMapper();var body=json.valueToTree(command(a));
  ((com.fasterxml.jackson.databind.node.ObjectNode)body).remove("publisherId");((com.fasterxml.jackson.databind.node.ObjectNode)body).put("publisherId",Long.toString(editor));
  mvc.perform(post("/v1/admin/articles").contentType("application/json").content(body.toString())).andExpect(status().isBadRequest());
  var legacy=new SaveArticleCommand("Legacy request","",category,editor,null,command(a).body(),true);
  problem("article-publisher-migration-required",()->articleAdmin.create(legacy));
  db.update("INSERT INTO article_publisher_organization_mapping VALUES(?,?,?,UTC_TIMESTAMP(6),'synthetic approved mapping')",editor,a,root);
  assertEquals(a,articleAdmin.create(legacy).publisherOrgId());assertNull(articles.getPublic(id).publisherOrgId());
  db.update("UPDATE article SET publisher_org_id=?,publisher_name_snapshot='Guessed current label' WHERE id=?",a,id);
  assertNull(articles.getPublic(id).publisherOrgId());problem("article-publisher-migration-required",()->articleAdmin.unpublish(id,StrongEtag.of("article",id,1L)));
  db.update("INSERT INTO article_publisher_migration_evidence VALUES(?,?,'Verified original signature',?,UTC_TIMESTAMP(6),'Synthetic historical signature proof')",id,a,root);
  db.update("UPDATE article SET publisher_name_snapshot='Verified original signature' WHERE id=?",id);
  assertEquals("Verified original signature",articles.getPublic(id).publisherNameSnapshot());
  var edited=articleAdmin.replace(id,command(a),StrongEtag.of("article",id,1L));assertEquals("Verified original signature",edited.publisherNameSnapshot());
 }

 @Test void learningOptionsUseOnlyTaskScopeAndAllowCrossOrganizationPublicMaterial() throws Exception {
  grant(editor,"ARTICLE_EDIT",a);grant(editor,"ARTICLE_PUBLISH",a);grant(editor,"ARTICLE_EDIT",b);grant(editor,"ARTICLE_PUBLISH",b);
  var first=live(a);var second=live(b);long learner=user();grant(learner,"LEARNING_MANAGE",a);use(learner);
  var options=context.getBean(cn.jualn.miniapp.module.learningtask.service.draft.LearningTaskArticleOptions.class);
  assertThrows(RuntimeException.class,()->adminQueries.getAdmin(first.id()));
  var page=options.list(null,"ORGANIZATION",a,null,null,1);assertEquals(1,page.items().size());assertNotNull(page.nextCursor());
  var next=options.list(null,"ORGANIZATION",a,null,page.nextCursor(),1);assertEquals(1,next.items().size());assertNotEquals(page.items().get(0).articleId(),next.items().get(0).articleId());
  assertEquals(2,options.list(null,"ORGANIZATION",a,null,null,20).items().size());
  var optionMvc=MockMvcBuilders.standaloneSetup(new cn.jualn.miniapp.module.learningtask.web.draft.LearningTaskArticleOptionsController(options)).setMessageConverters(new MappingJackson2HttpMessageConverter(new ObjectMapper())).build();
  record("ArticleReferenceOptionPage",optionMvc.perform(get("/v1/admin/learning-task-article-options").param("targetType","ORGANIZATION").param("organizationId",a)).andExpect(status().isOk()).andReturn().getResponse());
  assertThrows(ContractProblemException.class,()->options.list(null,"ORGANIZATION",b,null,null,20));
  assertThrows(ContractProblemException.class,()->options.list(null,"PLATFORM",a,null,null,20));
  grant(learner,"LEARNING_MANAGE",b);
  assertEquals("/problems/invalid-cursor",assertThrows(ContractProblemException.class,()->options.list(null,"ORGANIZATION",a,null,page.nextCursor(),1)).getType());
  use(editor);articleAdmin.unpublish(second.id(),tag(second));use(learner);
  assertEquals(1,options.list(null,"ORGANIZATION",a,null,null,20).items().size());
 }
 @Test void mediaSingleBatchAndOwnListEnforceExactArticleOrganization() {
  grant(editor,"ARTICLE_EDIT",a);grant(editor,"ARTICLE_PUBLISH",a);var editB=grant(editor,"ARTICLE_EDIT",b);var publishB=grant(editor,"ARTICLE_PUBLISH",b);
  assertTrue(dutyQueries.dutySummary(root,List.of("ARTICLE_EDIT","ARTICLE_PUBLISH")).items().stream().allMatch(i->i.effective()));
  assertTrue(unifiedQueries.effective(root,root,50,null).items().isEmpty());
  var first=articleAdmin.create(command(a));var second=articleAdmin.create(command(b));
  String object="article/retained/"+editor+"/"+key();
  db.update("INSERT INTO media_attachment(type,kind,registered,registered_by,object_key,url,original_name,sort_order,content_type,size_bytes,width,height,verified,retention) VALUES(1,'IMAGE',1,?,?,?,'Image',0,'image/png',100,2,2,1,'FORMAL')",editor,object,"https://cdn.example/"+object);
  long file=db.queryForObject("SELECT id FROM media_attachment WHERE object_key=?",Long.class,object);
  db.update("INSERT INTO event_attachment_link(target_type,target_id,attachment_id,display_order) VALUES(8,?,?,0)",second.id(),file);
  // Revoke only B's business scope; uploader status and media capability remain.
  for(String scope:editB.scopeGrantIds()) revoke("SCOPE",scope);
  for(String scope:publishB.scopeGrantIds()) revoke("SCOPE",scope);
  var access=context.getBean(cn.jualn.miniapp.module.media.api.MediaAccess.class);
  assertThrows(RuntimeException.class,()->access.authorizeReusableRead(file,editor));
  assertEquals("UNAVAILABLE",access.readAdminAttachments(List.of(file),editor).get(0).status());
  var management=context.getBean(cn.jualn.miniapp.module.media.service.attachment.AttachmentManagementService.class);
  assertEquals(0,management.list(editor,1,20).totalItems());
  db.update("INSERT INTO event_attachment_link(target_type,target_id,attachment_id,display_order) VALUES(8,?,?,0)",first.id(),file);
  access.authorizeReusableRead(file,editor);assertEquals("READY",access.readAdminAttachments(List.of(file),editor).get(0).status());
  assertEquals(List.of(file),management.list(editor,1,20).items().stream().map(i->i.getId()).toList());assertEquals(1,management.list(editor,1,20).totalItems());
 }
 @Test void deletionAndRestorationRetainCurrentOrganizationAuthorizationAndAudit() {
  grant(editor,"ARTICLE_EDIT",a);grant(editor,"ARTICLE_PUBLISH",a);var live=live(a);var hidden=articleAdmin.unpublish(live.id(),tag(live));
  db.update("UPDATE person_organization SET status='INACTIVE' WHERE id=?",a);
  articleAdmin.delete(hidden.id(),tag(hidden));var deleted=adminQueries.getAdmin(hidden.id());assertEquals("UNPUBLISHED",deleted.publishStatus());assertNotNull(deleted.deletedAt());
  var restored=articleAdmin.restore(hidden.id(),tag(deleted));assertEquals("UNPUBLISHED",restored.publishStatus());assertNull(restored.deletedAt());
  assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM article_organization_audit WHERE article_id=? AND operation='DELETE'",Integer.class,live.id()));
  assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM article_organization_audit WHERE article_id=? AND operation='RESTORE'",Integer.class,live.id()));
  assertFalse(interactions.isPubliclyVisible(live.id()));
 }

 @Test void foundationExpiryWhilePersistingAuditRollsBackArticleAndItsAudit() {
  var at=db.queryForObject("SELECT UTC_TIMESTAMP(6)",java.time.LocalDateTime.class).plusSeconds(3);
  var selected=new UnifiedModels.Selection("ARTICLE_EDIT",new UnifiedModels.Target("ORGANIZATION",null,a),at.atOffset(java.time.ZoneOffset.UTC).toString(),null);
  grantBy(root,editor,selected,rootAssignment);
  long count=db.queryForObject("SELECT COUNT(*) FROM article",Long.class);
  db.execute("CREATE TRIGGER foundation_article_audit_delay BEFORE INSERT ON article_organization_audit FOR EACH ROW DO SLEEP(5)");
  long start=System.nanoTime();
  try { assertThrows(cn.jualn.miniapp.common.exception.ContractProblemException.class,()->articleAdmin.create(command(a))); }
  finally {db.execute("DROP TRIGGER foundation_article_audit_delay");}
  assertTrue(java.time.Duration.ofNanos(System.nanoTime()-start).toMillis()>=4500,"The write must reach the real audit delay before expiry");
  assertEquals(count,db.queryForObject("SELECT COUNT(*) FROM article",Long.class));
  assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM article_organization_audit",Integer.class));
 }

 @Configuration @org.springframework.transaction.annotation.EnableTransactionManagement(proxyTargetClass=true)
 @Import({cn.jualn.miniapp.module.media.service.inspection.ManagedAttachmentInspector.class,cn.jualn.miniapp.module.person.service.access.PersonAuthorityGate.class,cn.jualn.miniapp.module.admin.operation.AdminAuditTestConfiguration.class,PersonBusinessScopes.class,PersonCatalog.class,cn.jualn.miniapp.module.person.service.access.DutyCandidateDirectory.class,TransactionalAuthorization.class,UnifiedDutyCatalog.class,UnifiedDutyReader.class,UnifiedAuthorizationService.class,UnifiedAuthorizationQueries.class,DutyCapabilityQueries.class,
 cn.jualn.miniapp.module.learningtask.service.draft.LearningTaskArticleOptions.class,cn.jualn.miniapp.module.learningtask.service.access.LearningTaskScopePolicy.class,cn.jualn.miniapp.module.learningtask.service.access.LearningTaskAuthorizationPolicy.class,cn.jualn.miniapp.module.article.service.read.ArticleReferences.class,cn.jualn.miniapp.module.user.service.account.UserCurrentLoginAccess.class})
 static class Config extends ArticleDatabaseTest.Config {
  @Override @Bean SqlSessionFactory sessions(DataSource source)throws Exception {
   var factory=super.sessions(source);for(String name:List.of("RbacMapper","PersonMapper","PersonBusinessMapper","DutyCandidateMapper","UnifiedMapper","ManagedPersonMapper","UserProfileMapper")) {var resource=new ClassPathResource("mapper/"+name+".xml");try(var in=resource.getInputStream()){new XMLMapperBuilder(in,factory.getConfiguration(),resource.toString(),factory.getConfiguration().getSqlFragments()).parse();}}
   var paging=new com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor();paging.addInnerInterceptor(new com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor(com.baomidou.mybatisplus.annotation.DbType.MYSQL));factory.getConfiguration().addInterceptor(paging);
   factory.getConfiguration().setCacheEnabled(false);return factory;
  }
  @Bean MapperFactoryBean<cn.jualn.miniapp.module.person.mapper.ManagedPersonMapper> managedPersonMapper(SqlSessionFactory s){return mapper(cn.jualn.miniapp.module.person.mapper.ManagedPersonMapper.class,s);}
  @Bean cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization current(RbacAuthorizationReader reader){return new cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization(reader);}
  @Bean cn.jualn.miniapp.module.user.service.recipient.UserLearningTaskRecipientService recipients(){return mock(cn.jualn.miniapp.module.user.service.recipient.UserLearningTaskRecipientService.class);}
  @Bean cn.jualn.miniapp.module.learningtask.service.assignment.LearningTaskResponsibilities responsibilities(){return mock(cn.jualn.miniapp.module.learningtask.service.assignment.LearningTaskResponsibilities.class);}
  @Bean MapperFactoryBean<cn.jualn.miniapp.module.user.mapper.UserProfileMapper> userProfileMapper(SqlSessionFactory s){return mapper(cn.jualn.miniapp.module.user.mapper.UserProfileMapper.class,s);}
  @Bean MapperFactoryBean<RbacMapper> rbacMapper(SqlSessionFactory s){return mapper(RbacMapper.class,s);}
  @Bean MapperFactoryBean<UnifiedMapper> unifiedMapper(SqlSessionFactory s){return mapper(UnifiedMapper.class,s);}
  @Bean MapperFactoryBean<PersonMapper> personMapper(SqlSessionFactory s){return mapper(PersonMapper.class,s);}
  @Bean MapperFactoryBean<cn.jualn.miniapp.module.person.mapper.DutyCandidateMapper> dutyCandidateMapper(SqlSessionFactory s){return mapper(cn.jualn.miniapp.module.person.mapper.DutyCandidateMapper.class,s);}
  @Bean MapperFactoryBean<PersonBusinessMapper> businessMapper(SqlSessionFactory s){return mapper(PersonBusinessMapper.class,s);}
  @Bean cn.jualn.miniapp.module.media.service.attachment.AttachmentManagementService attachmentManagement(cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization auth,cn.jualn.miniapp.module.media.mapper.MediaAttachmentMapper attachments,cn.jualn.miniapp.module.media.mapper.MediaUploadRecordMapper uploads,cn.jualn.miniapp.module.media.service.attachment.AttachmentMapping converter) {return new cn.jualn.miniapp.module.media.service.attachment.AttachmentManagementService(auth,attachments,uploads,converter,mock(cn.jualn.miniapp.module.content.service.target.AttachmentReferenceReader.class),mock(cn.jualn.miniapp.module.audit.service.history.AttachmentHistoryReader.class));}
  @Bean RbacCatalog catalog() { return new RbacCatalog(); }
  @Bean RbacAuthorizationReader reader(RbacMapper mapper,RbacCatalog catalog){return new RbacAuthorizationReader(mapper,catalog);}
  @Bean @Primary ArticleAuthorization actualAuthorization(cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization current){return new ArticleAuthorization(current);}
  @Bean @Primary ArticleOrganizationPolicy realPolicy(PersonBusinessScopes p,TransactionalAuthorization a,UnifiedDutyReader d,ArticleMapper m){return new ArticleOrganizationPolicy(p,a,d,m);}
 }
}
