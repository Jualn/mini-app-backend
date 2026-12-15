package cn.jualn.miniapp.module.learningtask;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.learningtask.api.ReviewCorrectionCommand;
import cn.jualn.miniapp.module.learningtask.entity.LearningTask;
import cn.jualn.miniapp.module.learningtask.mapper.LearningTaskLedgerMapper;
import cn.jualn.miniapp.module.learningtask.model.AllocationStatus;
import cn.jualn.miniapp.module.learningtask.model.AssignmentProgress;
import cn.jualn.miniapp.module.learningtask.model.AssignmentSubject;
import cn.jualn.miniapp.module.learningtask.model.LearningTaskEtags;
import cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems;
import cn.jualn.miniapp.module.learningtask.model.MaterialFileKind;
import cn.jualn.miniapp.module.learningtask.model.PublicationPurpose;
import cn.jualn.miniapp.module.learningtask.model.ReviewStatus;
import cn.jualn.miniapp.module.learningtask.model.SubmissionWindow;
import cn.jualn.miniapp.module.learningtask.model.SubmitterSummary;
import cn.jualn.miniapp.module.learningtask.model.TaskAudience;
import cn.jualn.miniapp.module.learningtask.model.TaskRecipient;
import cn.jualn.miniapp.module.learningtask.model.TaskRequirements;
import cn.jualn.miniapp.module.learningtask.model.TaskStatus;
import cn.jualn.miniapp.module.learningtask.model.TaskDetail;
import cn.jualn.miniapp.module.learningtask.model.TaskWriteResult;
import cn.jualn.miniapp.module.learningtask.service.access.LearningTaskAuthorizationPolicy;
import cn.jualn.miniapp.module.learningtask.service.access.LearningTaskScopePolicy;
import cn.jualn.miniapp.module.learningtask.service.access.TaskAction;
import cn.jualn.miniapp.module.learningtask.service.access.TaskReadScope;
import cn.jualn.miniapp.module.learningtask.service.assignment.LearningAssignmentQueries;
import cn.jualn.miniapp.module.learningtask.service.assignment.LearningAssignmentReads.AssignmentView;
import cn.jualn.miniapp.module.learningtask.service.assignment.LearningAssignmentReads;
import cn.jualn.miniapp.module.learningtask.service.assignment.LearningTaskAssignments;
import cn.jualn.miniapp.module.learningtask.service.assignment.RevokeAssignmentCommand;
import cn.jualn.miniapp.module.learningtask.service.audience.LearningTaskRecipientDisplays;
import cn.jualn.miniapp.module.learningtask.service.credit.LearningTaskCreditChanges;
import cn.jualn.miniapp.module.learningtask.service.draft.EditTaskCommand;
import cn.jualn.miniapp.module.learningtask.service.draft.LearningTaskDrafts;
import cn.jualn.miniapp.module.learningtask.service.draft.LearningTaskQueries;
import cn.jualn.miniapp.module.learningtask.service.draft.SaveDraftCommand;
import cn.jualn.miniapp.module.learningtask.service.notification.TaskNotice;
import cn.jualn.miniapp.module.learningtask.service.publication.AdjustDeadlineCommand;
import cn.jualn.miniapp.module.learningtask.service.publication.ApplyPreviewCommand;
import cn.jualn.miniapp.module.learningtask.service.publication.LearningTaskLifecycle;
import cn.jualn.miniapp.module.learningtask.service.publication.LearningTaskPublication;
import cn.jualn.miniapp.module.learningtask.service.publication.PreviewAudienceCommand;
import cn.jualn.miniapp.module.learningtask.service.review.LearningTaskReviews;
import cn.jualn.miniapp.module.learningtask.service.review.LearningTaskSubmitterSummaryReader;
import cn.jualn.miniapp.module.learningtask.service.review.ReviewDecision;
import cn.jualn.miniapp.module.learningtask.service.review.ReviewSubmissionCommand;
import cn.jualn.miniapp.module.learningtask.service.submission.LearningSubmissionReads.SubmissionView;
import cn.jualn.miniapp.module.learningtask.service.submission.LearningSubmissionReads;
import cn.jualn.miniapp.module.learningtask.service.submission.LearningTaskFiles;
import cn.jualn.miniapp.module.learningtask.service.submission.LearningTaskSubmissionQueries;
import cn.jualn.miniapp.module.learningtask.service.submission.LearningTaskSubmissions;
import cn.jualn.miniapp.module.learningtask.service.submission.SubmitMaterialCommand;
import cn.jualn.miniapp.module.learningtask.web.LearningTaskProblemAdvice;
import cn.jualn.miniapp.module.learningtask.web.assignment.LearningAssignmentConverter;
import cn.jualn.miniapp.module.learningtask.web.draft.LearningTaskDraftConverter;
import cn.jualn.miniapp.module.learningtask.web.submission.LearningSubmissionConverter;
import cn.jualn.miniapp.module.learningtask.web.submission.LearningTaskFileController;
import cn.jualn.miniapp.module.learningtask.web.submission.LearningTaskSubmissionController;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;

import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.Dependency;
import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.conflict;
import static cn.jualn.miniapp.module.learningtask.model.LearningTaskProblems.unavailable;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Real MySQL constraints, Mapper and Spring transaction proxy. Only unintegrated providers are doubles. */
@EnabledIfSystemProperty(named="event.test.jdbcUrl",matches="jdbc:mysql://127[.]0[.]0[.]1:[0-9]+/learning_task_test")
class LearningTaskDatabaseTest {
    @org.junit.jupiter.api.BeforeAll static void migrateDisposable() {
        String url=System.getProperty("event.test.jdbcUrl");
        if(url==null || !url.matches("jdbc:mysql://127[.]0[.]0[.]1:[0-9]+/learning_task_test"))throw new IllegalArgumentException("Disposable LearningTask DB only");
        String options="?sslMode=DISABLED&allowPublicKeyRetrieval=true&connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true";
        var admin=new JdbcTemplate(new DriverManagerDataSource(url.substring(0,url.lastIndexOf('/'))+"/mysql"+options,"root",""));
        admin.execute("CREATE DATABASE IF NOT EXISTS learning_task_test");
        var data=new DriverManagerDataSource(url+options,"root","");
        var before=org.flywaydb.core.Flyway.configure().dataSource(data).target("37").load();
        if(before.info().applied().length==0)before.migrate();
        var fixture=new JdbcTemplate(data);
        fixture.update("INSERT INTO user_profile(id,openid) VALUES(9,'legacy-learning-sentinel-user') ON DUPLICATE KEY UPDATE id=id");
        fixture.update("INSERT INTO post(user_id,title,content) SELECT 9,'legacy-learning-fixture','preserve-before-v38' WHERE NOT EXISTS(SELECT 1 FROM post WHERE title='legacy-learning-fixture')");
        var preAuthorization=org.flywaydb.core.Flyway.configure().dataSource(data).target("101").load();
        if (Integer.parseInt(preAuthorization.info().current().getVersion().getVersion()) < 102) {
            preAuthorization.migrate();
            fixture.update("INSERT INTO rbac_authorization_authority SELECT id,'ASSIGNMENT',UUID(),UTC_TIMESTAMP(6) "
                    + "FROM user_profile WHERE id=9 ON DUPLICATE KEY UPDATE source='ASSIGNMENT'");
            fixture.update("INSERT INTO rbac_user_role_assignment(id,user_id,role_code,namespace,scope_type,granted_at,version,grant_change_id) "
                    + "VALUES(UUID(),9,'ROOT','AUTHORIZATION','GLOBAL',UTC_TIMESTAMP(6),UUID(),UUID())");
        }
        var flyway=org.flywaydb.core.Flyway.configure().dataSource(data).load();flyway.migrate();flyway.validate();
    }
    AnnotationConfigApplicationContext context;
    private LearningTaskDrafts drafts;
    private LearningTaskQueries catalog;
    private LearningTaskPublication publication;
    private LearningTaskLifecycle lifecycle;
    private LearningTaskCreditChanges creditChanges;
    private LearningTaskReviews reviews;
    private LearningTaskAssignments allocation;
    private LearningAssignmentReads assignmentReads;
    private LearningTaskSubmissions materials;
    private LearningSubmissionReads submissionReads;
    JdbcTemplate db;
    TestProviders provider;
    MutableClock clock;
    final LocalDateTime start=LocalDateTime.of(2026,10,14,10,0);
    @BeforeEach void setup() {
        context=new AnnotationConfigApplicationContext(Config.class);
        drafts = context.getBean(LearningTaskDrafts.class);
        catalog = context.getBean(LearningTaskQueries.class);
        publication = context.getBean(LearningTaskPublication.class);
        lifecycle = context.getBean(LearningTaskLifecycle.class);
        creditChanges = context.getBean(LearningTaskCreditChanges.class);
        reviews = context.getBean(LearningTaskReviews.class);
        allocation = context.getBean(LearningTaskAssignments.class);
        assignmentReads = context.getBean(LearningAssignmentReads.class);
        materials = context.getBean(LearningTaskSubmissions.class);
        submissionReads = context.getBean(LearningSubmissionReads.class);
        db=context.getBean(JdbcTemplate.class);
        provider=context.getBean(TestProviders.class); clock=context.getBean(MutableClock.class); at(start);
        for (Object owner : List.of(drafts, catalog, publication, lifecycle, creditChanges, reviews, allocation, assignmentReads, materials, submissionReads))
            assertTrue(org.springframework.aop.support.AopUtils.isAopProxy(owner), owner.getClass().getName());
        db.update("INSERT INTO user_profile(id,openid) VALUES(42,'learning-user42'),(43,'learning-user43') ON DUPLICATE KEY UPDATE openid=VALUES(openid)");
        // Keep FK checks active, including the circular latest-submission history relation.
        db.update("UPDATE learning_task_assignment SET latest_submission_id=NULL");
        db.update("DELETE FROM media_learning_receipt");db.update("DELETE FROM media_learning_file");db.update("DELETE FROM media_learning_upload");
        for(String table:List.of("learning_task_request","learning_task_audit","learning_task_preview","learning_task_submission","learning_task_assignment","learning_task"))
            { db.update("DELETE FROM "+table); }
        db.update("DELETE FROM outbox_event WHERE topic='learning-task.test'");
    }
    @AfterEach void close() { if(context!=null) { context.close(); } }
    @Test void videoOnlySubmissionBindsAllBytesAtomicallyAndRetainsRejectedHistory() throws Exception {
        var sessions=context.getBean(SqlSessionFactory.class);
        var mediaType=cn.jualn.miniapp.module.media.mapper.LearningMaterialMapper.class;
        if(!sessions.getConfiguration().hasMapper(mediaType)) sessions.getConfiguration().addMapper(mediaType);
        var mediaMapper=new org.mybatis.spring.SqlSessionTemplate(sessions).getMapper(mediaType);
        var storage=org.mockito.Mockito.mock(cn.jualn.miniapp.module.media.service.LearningMaterialStorage.class);
        org.mockito.Mockito.when(storage.kinds()).thenReturn(List.of("VIDEO"));org.mockito.Mockito.when(storage.configuredKinds()).thenReturn(List.of("VIDEO"));
        org.mockito.Mockito.when(storage.credentials(org.mockito.ArgumentMatchers.anyString(),org.mockito.ArgumentMatchers.anyList(),org.mockito.ArgumentMatchers.any())).thenAnswer(call->{
            java.time.LocalDateTime expiry=call.getArgument(2);
            return new cn.jualn.miniapp.module.media.bo.PointMaterialBO.Credentials("fixture-private-123","fixture",call.getArgument(1),"redacted","redacted","redacted",expiry.minusSeconds(10).toEpochSecond(java.time.ZoneOffset.UTC),null,call.getArgument(0),expiry.minusSeconds(10));
        });
        var media=new cn.jualn.miniapp.module.media.service.LearningMaterialService(mediaMapper,storage,context.getBean(DataSourceTransactionManager.class),clock);
        provider.fileBinding=(user,assignment,submission,files,requirements)->media.bind(user,assignment,submission,files,requirements.allowedFileKinds().stream().map(Enum::name).toList());
        var rules=new TaskRequirements(false,0,1,1,List.of(MaterialFileKind.VIDEO));var current=ready(rules,true);
        var ids=new LearningTaskDraftConverter();
        var converter=new LearningAssignmentConverter(ids);
        var queries=new LearningAssignmentQueries(assignmentReads,provider,context.getBean(cn.jualn.miniapp.module.learningtask.mapper.LearningTaskSliceMapper.class),context.getBean(LearningTaskLedgerMapper.class),catalog,org.mockito.Mockito.mock(LearningTaskRecipientDisplays.class),clock);
        var files=new LearningTaskFiles(submissionReads,assignmentReads,queries,provider,media,org.mockito.Mockito.mock(LearningTaskAuthorizationPolicy.class),org.mockito.Mockito.mock(LearningTaskScopePolicy.class),context.getBean(DataSourceTransactionManager.class));
        var errors=new cn.jualn.miniapp.common.exception.GlobalExceptionHandler();
        var wireJson=new cn.jualn.miniapp.config.JacksonConfig().objectMapper(new org.springframework.http.converter.json.Jackson2ObjectMapperBuilder());
        wireJson.addMixIn(org.springframework.http.ProblemDetail.class,org.springframework.http.converter.json.ProblemDetailJacksonMixin.class);
        var mvc=org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup(new LearningTaskFileController(files),
            new LearningTaskSubmissionController(submissionReads,materials,reviews,provider,queries,org.mockito.Mockito.mock(LearningTaskSubmissionQueries.class), new LearningSubmissionConverter(converter)))
            .setControllerAdvice(new LearningTaskProblemAdvice(),errors).setMessageConverters(new org.springframework.http.converter.json.MappingJackson2HttpMessageConverter(wireJson)).build();
        java.util.function.Function<TaskWriteResult,Long> video=result->{
            Runnable owner=()->assignmentReads.mine(result.task().taskId(),result.assignment().assignmentId());
            var upload=media.upload(42,result.assignment().assignmentId(),List.of(new cn.jualn.miniapp.module.media.bo.PointMaterialBO.Declaration("成果.mp4","VIDEO","video/mp4",100)),key(),owner,owner);
            return Long.parseLong(media.register(42,result.assignment().assignmentId(),upload.uploadId(),0,key(),owner,owner).fileId());
        };
        long first=video.apply(current);
        String assignmentPath="/v1/users/me/learning-task-assignments/"+current.assignment().assignmentId();
        var wireResponses=new java.util.ArrayList<java.util.Map<String,Object>>();
        var credentialsResponse=mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(assignmentPath+"/file-upload-credentials").contentType("application/json").header("Idempotency-Key",key()).content("{\"files\":[{\"fileName\":\"proof.mp4\",\"kind\":\"VIDEO\",\"contentType\":\"video/mp4\",\"sizeBytes\":100}]}"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.expiredTime").isNumber()).andReturn().getResponse();
        recordBusinessWire(wireResponses,"LearningTaskFileCredentials",credentialsResponse);
        var submittedResponse=mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(assignmentPath+"/submissions").contentType("application/json").header("If-Match",assignmentTag(current)).header("Idempotency-Key",key()).content("{\"fileIds\":[\""+first+"\"]}"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isCreated()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.fileIds[0]").value(Long.toString(first))).andReturn().getResponse();
        recordBusinessWire(wireResponses,"LearningTaskSubmission",submittedResponse);
        long submitted=db.queryForObject("SELECT latest_submission_id FROM learning_task_assignment WHERE id=?",Long.class,current.assignment().assignmentId());
        var pending=submissionReads.ownSubmission(current.task().taskId(),current.assignment().assignmentId(),submitted);
        var fileResponse=mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(assignmentPath+"/files/"+first))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.unboundExpiresAt").doesNotExist()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("Cache-Control","no-store")).andReturn().getResponse();
        recordBusinessWire(wireResponses,"LearningTaskFile",fileResponse);
        org.mockito.Mockito.when(storage.access(org.mockito.ArgumentMatchers.anyString(),org.mockito.ArgumentMatchers.any())).thenAnswer(call->new cn.jualn.miniapp.module.media.bo.PointMaterialBO.Access("https://private.invalid/synthetic",call.getArgument(1)));
        var accessResponse=mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(assignmentPath+"/files/"+first+"/access")).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk()).andReturn().getResponse();
        recordBusinessWire(wireResponses,"LearningTaskFileAccess",accessResponse);
        provider.user=43;
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(assignmentPath+"/files/"+first)).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isNotFound());provider.user=42;
        assertNull(pending.submission().text());assertEquals(AssignmentProgress.PENDING_REVIEW,pending.assignment().progress());assertNull(pending.assignment().completedAt());
        var rejected=review(pending,ReviewDecision.REJECT);long second=video.apply(rejected);
        var resubmitted=materials.submit(current.task().taskId(),current.assignment().assignmentId(),new SubmitMaterialCommand(null,List.of(second),null),assignmentTag(rejected),key());
        assertEquals(2,resubmitted.submission().attempt());
        var history=submissionReads.history(current.task().taskId(),current.assignment().assignmentId());assertEquals(2,history.size());assertEquals(List.of(first),history.get(0).fileIds());assertEquals(ReviewStatus.REJECTED,history.get(0).reviewStatus());
        assertEquals(pending.submission().submissionId(),db.queryForObject("SELECT submission_id FROM media_learning_file WHERE file_id=?",Long.class,first));
        var another=ready(rules,true);long submissions=count("learning_task_submission");
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/v1/users/me/learning-task-assignments/"+another.assignment().assignmentId()+"/files/"+first)).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isNotFound());
        problem(400,()->materials.submit(another.task().taskId(),another.assignment().assignmentId(),new SubmitMaterialCommand(null,List.of(first),null),assignmentTag(another),key()));
        assertEquals(submissions,count("learning_task_submission"));assertEquals(AssignmentProgress.NOT_STARTED,assignmentReads.mine(another.task().taskId(),another.assignment().assignmentId()).assignment().progress());
        JsonNode capabilities = wireJson.valueToTree(media.capabilities());
        wireResponses.add(java.util.Map.of("schema","LearningTaskFileCapabilities","status",200,"producer","Media service with storage double","body",capabilities));
        new ObjectMapper().writerWithDefaultPrettyPrinter().writeValue(java.nio.file.Path.of("target/learning-task-v1-business-http-responses.json").toFile(),wireResponses);
    }
    private void recordBusinessWire(java.util.List<java.util.Map<String,Object>> evidence,String schema,org.springframework.mock.web.MockHttpServletResponse response) throws Exception {
        evidence.add(java.util.Map.of("schema",schema,"status",response.getStatus(),"producer","MockMvc / real MySQL; synthetic identity and storage double","body",new ObjectMapper().readTree(response.getContentAsString(java.nio.charset.StandardCharsets.UTF_8))));
    }
    @Test void expiredPreviewAndReceiptKeepFrozenMembersButLoseApplicability() {
        var draft=draft(rules(true,0,false),false);String requestKey=key();
        var command=new PreviewAudienceCommand(PublicationPurpose.PUBLISH,draft.task().audience());
        var original=publication.preview(draft.task().taskId(),command,taskTag(draft),requestKey);
        assertTrue(original.canApply());at(start.plusMinutes(5));
        var expired=publication.preview(draft.task().taskId(),original.previewId());
        assertEquals(original.members(),expired.members());assertTrue(!expired.canApply());
        assertTrue(!LearningTaskEtags.preview(original).equals(LearningTaskEtags.preview(expired)));
        assertEquals(expired,publication.preview(draft.task().taskId(),command,"old-tag",requestKey));
        assertEquals(original.members(),publication.previewMembers(draft.task().taskId(),original.previewId(),1,20).items());
        problem(409,()->publication.apply(draft.task().taskId(),new ApplyPreviewCommand(original.previewId(),null),PublicationPurpose.PUBLISH,taskTag(draft),key()));
        provider.failure=Dependency.AUTHORIZATION;
        problem(503,()->publication.preview(draft.task().taskId(),original.previewId()));
    }
    @Test void blockedExistingResponsibilityHasOnlyOnePreviewClassification() {
        var current=ready(rules(true,0,false),false);provider.unavailableUsers=Set.of(42L);
        var preview=publication.preview(current.task().taskId(),new PreviewAudienceCommand(PublicationPurpose.ADD,new TaskAudience(List.of(),List.of("42","43"),null,null)),taskTag(current),key());
        assertEquals(2,preview.members().size());assertEquals(1,preview.blockedCount());assertEquals(0,preview.alreadyAssignedCount());assertEquals(1,preview.newAssignmentCount());
        assertTrue(!preview.canApply());
    }
    @Test void originalSubmittingAccountCannotReviewAndHasNoSideEffects() {
        provider.resolved=List.of(9L);provider.user=9;
        var current=ready(rules(false,1,false),true);var pending=material(current,"本人提交成果");
        long audits=count("learning_task_audit"),notifications=count("outbox_event");
        problem(403,()->review(pending,ReviewDecision.APPROVE));
        var unchanged=assignmentReads.mine(pending.task().taskId(),pending.assignment().assignmentId());
        assertEquals(AssignmentProgress.PENDING_REVIEW,unchanged.assignment().progress());assertNull(unchanged.assignment().completedAt());
        assertEquals("PENDING_REVIEW",db.queryForObject("SELECT review_status FROM learning_task_submission WHERE id=?",String.class,pending.submission().submissionId()));
        assertEquals(audits,count("learning_task_audit"));assertEquals(notifications,count("outbox_event"));
    }
    @Test void unavailableDeliveryDoesNotBreakDeadlineReviewRevocationOrCancellation() {
        var current=ready(rules(false,1,false),true);var pending=material(current,"已提交成果");provider.unavailableUsers=Set.of(42L);
        var approved=review(pending,ReviewDecision.APPROVE);assertEquals(AssignmentProgress.COMPLETED,approved.assignment().progress());
        var changed=lifecycle.deadline(current.task().taskId(),new AdjustDeadlineCommand(start.plusDays(2),"调整截止"),taskTag(approved),key());
        var assignment=assignmentReads.adminAssignment(current.task().taskId(),current.assignment().assignmentId());
        problem(409,()->allocation.revoke(current.task().taskId(),current.assignment().assignmentId(),new RevokeAssignmentCommand("责任撤销"),assignmentTag(assignment),key()));
        assertEquals("ACCOUNT_UNAVAILABLE",provider.lastNotices.get(0).availability());
        var cancelled=lifecycle.cancel(current.task().taskId(),"停止任务",taskTag(changed),key());
        assertEquals(TaskStatus.CANCELLED,cancelled.task().status());
        provider.unavailableUsers=Set.of();var another=ready(rules(true,0,false),false);provider.unavailableUsers=Set.of(42L);
        lifecycle.cancel(another.task().taskId(),"接收账号失效后取消",taskTag(another),key());
        assertEquals("ACCOUNT_UNAVAILABLE",provider.lastNotices.get(0).availability());
        assertEquals(Long.valueOf(42),provider.lastNotices.get(0).userId());
    }
    void at(LocalDateTime t) { clock.value.set(t.atZone(ZoneId.of("Asia/Shanghai")).toInstant()); }
    String key() { return UUID.randomUUID().toString(); }
    TaskRequirements rules(boolean confirmation, int text, boolean optionalFiles) {
        return new TaskRequirements(confirmation,text,0,optionalFiles?1:0,optionalFiles?List.of(MaterialFileKind.PDF):List.of());
    }
    SaveDraftCommand command(TaskRequirements rules,boolean review) {
        return new SaveDraftCommand("专题学习","任务说明",null,rules,review,start.plusDays(1),new TaskAudience(List.of(),List.of("42"),null,null));
    }
    TaskWriteResult draft(TaskRequirements rules,boolean review) { return drafts.create(command(rules,review),key()); }
    String taskTag(TaskDetail task) { return LearningTaskEtags.task(task); }
    String taskTag(TaskWriteResult r) { return taskTag(r.task()); }
    String assignmentTag(TaskWriteResult r) { return LearningTaskEtags.assignment(r.task(),r.assignment()); }
    String assignmentTag(AssignmentView r) { return LearningTaskEtags.assignment(r.task(),r.assignment()); }
    String submissionTag(SubmissionView r) { return LearningTaskEtags.review(r.task(),r.assignment(),r.submission(),new cn.jualn.miniapp.module.learningtask.model.SubmitterSummary("UNAVAILABLE",null)); }
    String submissionTag(TaskWriteResult r) { return LearningTaskEtags.review(r); }
    TaskWriteResult publish(TaskWriteResult draft) {
        var p=publication.preview(draft.task().taskId(),new PreviewAudienceCommand(PublicationPurpose.PUBLISH,draft.task().audience()),taskTag(draft),key());
        return publication.apply(draft.task().taskId(),new ApplyPreviewCommand(p.previewId(),null),PublicationPurpose.PUBLISH,taskTag(draft),key());
    }
    TaskWriteResult ready(TaskRequirements rules,boolean review) {
        at(start);
        var t=publish(draft(rules,review)); long id=db.queryForObject("SELECT id FROM learning_task_assignment WHERE task_id=?",Long.class,t.task().taskId());
        var assignment = assignmentReads.mine(t.task().taskId(),id);
        return new TaskWriteResult(assignment.task(), assignment.assignment(), null, null, 0, 0);
    }
    TaskWriteResult material(TaskWriteResult r,String text) {
        return material(r.task(), r.assignment().assignmentId(), text);
    }
    TaskWriteResult material(AssignmentView r,String text) {
        return material(r.task(), r.assignment().assignmentId(), text);
    }
    private TaskWriteResult material(TaskDetail task,long assignmentId,String text) {
        var current=assignmentReads.mine(task.taskId(),assignmentId);
        return materials.submit(task.taskId(),assignmentId,new SubmitMaterialCommand(text,List.of(),task.requirements().confirmationRequired()?true:null),assignmentTag(current),key());
    }
    TaskWriteResult review(SubmissionView r, ReviewDecision decision) {
        return review(new TaskWriteResult(r.task(), r.assignment(), r.submission(), null, 0, 0), decision);
    }
    TaskWriteResult review(TaskWriteResult r,ReviewDecision decision) {
        return reviews.review(r.task().taskId(),r.assignment().assignmentId(),r.submission().submissionId(),new ReviewSubmissionCommand(decision,decision==ReviewDecision.REJECT?"请补充":null),submissionTag(r),key());
    }
    long count(String table) { return db.queryForObject("SELECT COUNT(*) FROM "+table,Long.class); }
    ContractProblemException problem(int status,Runnable action) {
        var e=assertThrows(ContractProblemException.class,action::run); assertEquals(status,e.getStatus().value()); return e;
    }
    @Test void editedRequirementsRequireAcknowledgementUntilFirstFormalSubmission() {
        var original = ready(rules(false, 1, false), true);
        long task = original.task().taskId();
        long assignment = original.assignment().assignmentId();
        var change = new EditTaskCommand(null, null, false, null, rules(false, 3, false), null, null, null);
        var updated = drafts.edit(task, change, taskTag(original));
        assertEquals(2L, updated.task().configurationVersion());
        assertEquals("/problems/learning-task-requirements-changed", problem(409, () ->
                materials.submit(task, assignment, new SubmitMaterialCommand("三字以上", List.of(), null, "1"), assignmentTag(original), key())).getType());
        var current = assignmentReads.mine(task, assignment);
        materials.submit(task, assignment, new SubmitMaterialCommand("三字以上", List.of(), null, "2"), assignmentTag(current), key());
        assertEquals("/problems/learning-task-rule-frozen", problem(409, () ->
                drafts.edit(task, new EditTaskCommand(null, null, false, null, rules(false, 4, false), null, null, null), taskTag(updated))).getType());
    }

    @Test void reopenedWindowAndReviewCorrectionPreserveOriginalDecision() {
        var initial = ready(rules(false, 1, false), true);
        long task = initial.task().taskId();
        long assignment = initial.assignment().assignmentId();
        at(initial.task().firstDeadline().plusHours(1));
        var closedWindow = assignmentReads.mine(task, assignment);
        var ends = initial.task().firstDeadline().plusDays(1).atOffset(java.time.ZoneOffset.ofHours(8));
        var reopened = allocation.window(task, assignment,
                new SubmissionWindow("FIRST_SUBMISSION", ends, false, "补开期限"),
                assignmentTag(closedWindow), key());
        assertEquals(ends.toLocalDateTime(), reopened.assignment().effectiveFirstDeadline());
        assertEquals(false, reopened.assignment().firstSubmissionWindow().creditEligible());
        var original = review(material(reopened, "个人补交材料"), ReviewDecision.APPROVE);
        var corrected = reviews.correct(task, assignment,
                new ReviewCorrectionCommand(original.submission().submissionId(),
                        "REJECT", "复核后发现成果不符合要求"), assignmentTag(original), key());
        assertEquals(AssignmentProgress.REJECTED, corrected.assignment().progress());
        assertEquals(ReviewStatus.APPROVED, corrected.submission().reviewStatus());
        assertEquals("REJECT", corrected.assignment().latestReviewCorrection().decision());
    }

    @Test void confirmationHasNoSubmissionAndCompletionSurvivesDeniedRevocationAndCancellation() {
        var r=ready(rules(true,0,true),false);
        var done=allocation.confirm(r.task().taskId(),r.assignment().assignmentId(),assignmentTag(r),key());
        assertEquals(AssignmentProgress.COMPLETED,done.assignment().progress()); assertNull(done.assignment().firstSubmittedAt());
        assertEquals(0,count("learning_task_submission")); assertNotNull(done.assignment().confirmedAt());
        problem(409,()->allocation.revoke(done.task().taskId(),done.assignment().assignmentId(),new RevokeAssignmentCommand("普通撤销"),assignmentTag(done),key()));
        var unchanged=assignmentReads.adminAssignment(done.task().taskId(),done.assignment().assignmentId());
        assertEquals(done.assignment().completedAt(),unchanged.assignment().completedAt()); assertEquals("COMPLETED",unchanged.assignment().displayStatus());
        var cancelled=lifecycle.cancel(done.task().taskId(),"取消任务",taskTag(done),key());
        var history=assignmentReads.mine(done.task().taskId(),done.assignment().assignmentId());
        assertEquals(TaskStatus.CANCELLED,cancelled.task().status()); assertEquals("COMPLETED",history.assignment().displayStatus());
        assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM learning_task_audit WHERE exceptional=1",Integer.class));
    }
    @Test void combinedConfirmationCannotBypassMaterialsAndCodePointsAreNotUtf16Units() {
        var r=ready(rules(true,2,false),true);
        problem(409,()->allocation.confirm(r.task().taskId(),r.assignment().assignmentId(),assignmentTag(r),key()));
        problem(400,()->materials.submit(r.task().taskId(),r.assignment().assignmentId(),new SubmitMaterialCommand(" 😀 ",List.of(),true),assignmentTag(r),key()));
        problem(400,()->materials.submit(r.task().taskId(),r.assignment().assignmentId(),new SubmitMaterialCommand("\u00a0😀\u00a0",List.of(),true),assignmentTag(r),key()));
        problem(400,()->materials.submit(r.task().taskId(),r.assignment().assignmentId(),new SubmitMaterialCommand("学习",List.of(),null),assignmentTag(r),key()));
        assertEquals(0,count("learning_task_submission"));
        var pending=material(r," 😀学 ");
        assertEquals(AssignmentProgress.PENDING_REVIEW,pending.assignment().progress()); assertNull(pending.assignment().completedAt());
        assertEquals(pending.submission().submittedAt(),pending.submission().confirmedAt());
        var done=review(pending,ReviewDecision.APPROVE); assertEquals(AssignmentProgress.COMPLETED,done.assignment().progress());
        problem(409,()->material(done,"新的学习材料"));
    }
    @Test void reviewConfigurationIsValidatedAfterPatchMergeAndPublishedRequirementsAreFrozen() {
        var c=command(rules(true,0,false),true);
        problem(400,()->drafts.create(c,key()));
        var d=draft(rules(true,0,false),false);
        problem(400,()->drafts.edit(d.task().taskId(),new EditTaskCommand(null,null,false,null,null,true,null,null),taskTag(d)));
        var t=publish(d);
        problem(409,()->drafts.edit(t.task().taskId(),new EditTaskCommand(null,null,true,null,null,null,null,null),taskTag(t)));
        var changed=drafts.edit(t.task().taskId(),new EditTaskCommand("更正标题",null,false,null,null,null,null,null),taskTag(t));
        assertEquals("更正标题",changed.task().title());
        assertEquals(t.task().requirements(),changed.task().requirements());
    }
    @Test void exactFirstDeadlineRejectsButOneMicrosecondBeforeAcceptsAndDeadlineDoesNotChangeStatus() {
        var r=ready(rules(false,1,false),false);
        at(r.task().firstDeadline().minusNanos(1000)); var done=material(r,"按时");
        assertTrue(done.assignment().onTimeFirstSubmission());
        var next=ready(rules(false,1,false),false); at(next.task().firstDeadline());
        problem(409,()->material(next,"刚好截止"));
        assertEquals(TaskStatus.PUBLISHED,catalog.get(next.task().taskId()).status());
        assertEquals("OVERDUE",assignmentReads.mine(next.task().taskId(),next.assignment().assignmentId()).assignment().displayStatus());
    }
    @Test void firstRejectionGrantsFixedWindowAndRepeatedRejectionAndDeadlineChangeNeverExtendIt() {
        var r=ready(rules(true,1,false),true); var submitted=material(r,"第一次");
        at(r.task().firstDeadline().plusHours(1)); var rejected=review(submitted,ReviewDecision.REJECT);
        LocalDateTime fixed=start.plusDays(1).plusHours(73);
        assertEquals(fixed,rejected.assignment().supplementDeadline());
        assertNull(rejected.assignment().completedAt()); assertEquals("RESUBMISSION_REQUIRED",rejected.assignment().displayStatus());
        problem(409,()->lifecycle.close(r.task().taskId(),taskTag(r),key()));
        var changed=lifecycle.deadline(r.task().taskId(),new AdjustDeadlineCommand(fixed.plusDays(3),"首次截止调整"),taskTag(r),key());
        var second=material(rejected,"第二次");
        assertEquals(2,second.submission().attempt()); assertEquals(submitted.assignment().firstSubmittedAt(),second.assignment().firstSubmittedAt());
        assertEquals(submitted.assignment().confirmedAt(),second.assignment().confirmedAt());
        at(fixed.plusHours(1)); var twice=review(second,ReviewDecision.REJECT);
        assertEquals(fixed,twice.assignment().supplementDeadline());
        problem(409,()->material(twice,"第三次"));
        assertEquals(2,submissionReads.history(r.task().taskId(),r.assignment().assignmentId()).size());
        assertEquals(ReviewStatus.REJECTED,submissionReads.history(r.task().taskId(),r.assignment().assignmentId()).get(0).reviewStatus());
        at(changed.task().firstDeadline()); assertEquals(TaskStatus.CLOSED,lifecycle.close(r.task().taskId(),taskTag(changed),key()).task().status());
    }
    @Test void rejectionBeforeFirstDeadlineUsesLaterPublishedDeadlineAndBoundaryIsExclusive() {
        var r=ready(rules(false,1,false),true);
        var extended=lifecycle.deadline(r.task().taskId(),new AdjustDeadlineCommand(start.plusDays(7),"延长"),taskTag(r),key());
        var submitted=material(r,"材料"); var rejected=review(submitted,ReviewDecision.REJECT);
        assertEquals(start.plusDays(7),rejected.assignment().supplementDeadline());
        at(start.plusDays(7)); problem(409,()->material(rejected,"补交"));
        assertEquals(TaskStatus.CLOSED,lifecycle.close(r.task().taskId(),taskTag(extended),key()).task().status());
    }
    @Test void candidateSafetyIsOutsideTransactionAndWriteRechecksAuthorizationAndVersion() {
        provider.safetyHook=()-> {
            org.junit.jupiter.api.Assertions.assertFalse(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive());
            provider.failure=Dependency.AUTHORIZATION;
        };
        problem(503,()->draft(rules(true,0,false),false));
        assertEquals(0,count("learning_task"));
        provider.failure=null; provider.safetyHook=null;
        var original=draft(rules(true,0,false),false);
        provider.safetyHook=()-> {
            org.junit.jupiter.api.Assertions.assertFalse(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive());
            provider.safetyHook=null;
            drafts.edit(original.task().taskId(),new EditTaskCommand("other writer",null,false,null,null,null,null,null),taskTag(original));
        };
        problem(412,()->drafts.edit(original.task().taskId(),new EditTaskCommand("stale candidate",null,false,null,null,null,null,null),taskTag(original)));
        assertEquals("other writer",catalog.get(original.task().taskId()).title());
    }
    @Test void submissionSafetyRunsOutsideLocksAndRechecksDeadlineAndAccount() {
        var r=ready(rules(false,1,false),false);
        provider.safetyHook=()-> {
            org.junit.jupiter.api.Assertions.assertFalse(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive());
            at(r.task().firstDeadline());
        };
        problem(409,()->materials.submit(r.task().taskId(),r.assignment().assignmentId(),new SubmitMaterialCommand("候选文字",List.of(),null),assignmentTag(r),key()));
        assertEquals(0,count("learning_task_submission"));
        at(start); provider.safetyHook=()->provider.failure=Dependency.AUTHORIZATION;
        problem(503,()->materials.submit(r.task().taskId(),r.assignment().assignmentId(),new SubmitMaterialCommand("候选文字",List.of(),null),assignmentTag(r),key()));
        provider.failure=null; provider.safetyHook=null;
        assertNull(assignmentReads.mine(r.task().taskId(),r.assignment().assignmentId()).assignment().completedAt());
    }
    @Test void submissionCandidateCannotPublishAfterTaskChangesDuringRemoteSafety() {
        var r=ready(rules(false,1,false),false);
        provider.safetyHook=()-> {
            org.junit.jupiter.api.Assertions.assertFalse(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive());
            lifecycle.cancel(r.task().taskId(),"安全检查期间取消",taskTag(r),key());
        };
        problem(412,()->materials.submit(r.task().taskId(),r.assignment().assignmentId(),new SubmitMaterialCommand("候选文字",List.of(),null),assignmentTag(r),key()));
        assertEquals(0,count("learning_task_submission"));
        assertNull(assignmentReads.mine(r.task().taskId(),r.assignment().assignmentId()).assignment().completedAt());
    }
    @Test void previewClassificationRemainsFrozenAfterApplyAndExpiry() {
        var draft=draft(rules(true,0,false),false);
        var preview=publication.preview(draft.task().taskId(),new PreviewAudienceCommand(PublicationPurpose.PUBLISH,draft.task().audience()),taskTag(draft),key());
        publication.apply(draft.task().taskId(),new ApplyPreviewCommand(preview.previewId(),null),PublicationPurpose.PUBLISH,taskTag(draft),key());
        assertEquals(1,publication.preview(draft.task().taskId(),preview.previewId()).newAssignmentCount());
        org.junit.jupiter.api.Assertions.assertFalse(publication.previewMembers(draft.task().taskId(),preview.previewId(),1,20).items().get(0).alreadyAssigned());
        // V66 made the frozen subject members authoritative; legacy V44 user-only classification columns were retired.
        db.update("UPDATE learning_task_preview SET new_assignment_count=NULL,already_assigned_count=NULL WHERE id=?",preview.previewId());
        at(start.plusMinutes(10));
        assertEquals(1,publication.preview(draft.task().taskId(),preview.previewId()).newAssignmentCount());
        assertEquals(1,publication.previewMembers(draft.task().taskId(),preview.previewId(),1,20).totalItems());
    }
    @Test void closeWaitsForPendingReviewAfterDeadlineAndTerminalTasksCannotReopen() {
        var r=ready(rules(false,1,false),true); var pending=material(r,"材料"); at(r.task().firstDeadline());
        problem(409,()->lifecycle.close(r.task().taskId(),taskTag(r),key()));
        assertEquals("PENDING_REVIEW",assignmentReads.mine(r.task().taskId(),r.assignment().assignmentId()).assignment().displayStatus());
        review(pending,ReviewDecision.APPROVE);
        var closed=lifecycle.close(r.task().taskId(),taskTag(r),key());
        problem(409,()->lifecycle.cancel(r.task().taskId(),"不能取消",taskTag(closed),key()));
        problem(409,()->lifecycle.deadline(r.task().taskId(),new AdjustDeadlineCommand(start.plusDays(9),"不能重开"),taskTag(closed),key()));
    }
    @Test void sameKeyReplaysOriginalSnapshotBeforeOldEtagButConflictingBodyAndOtherOwnerFail() {
        var r=ready(rules(false,1,false),true); String key=key(); SubmitMaterialCommand c=new SubmitMaterialCommand("原成果",List.of(),null);
        var first=materials.submit(r.task().taskId(),r.assignment().assignmentId(),c,assignmentTag(r),key);
        var reviewed=review(first,ReviewDecision.APPROVE);
        assertEquals(first,materials.submit(r.task().taskId(),r.assignment().assignmentId(),c,"invalid old etag",key));
        assertEquals(AssignmentProgress.COMPLETED,assignmentReads.mine(r.task().taskId(),r.assignment().assignmentId()).assignment().progress());
        problem(409,()->materials.submit(r.task().taskId(),r.assignment().assignmentId(),new SubmitMaterialCommand("换正文",List.of(),null),assignmentTag(reviewed),key));
        provider.user=43; problem(404,()->materials.submit(r.task().taskId(),r.assignment().assignmentId(),c,assignmentTag(r),key));
        assertEquals(1,count("learning_task_submission"));
    }
    @Test void confirmIsIdempotentAndFreshRepeatedCompletionCannotAddFacts() {
        var r=ready(rules(true,0,false),false); String key=key();
        var done=allocation.confirm(r.task().taskId(),r.assignment().assignmentId(),assignmentTag(r),key);
        assertEquals(done,allocation.confirm(r.task().taskId(),r.assignment().assignmentId(),assignmentTag(r),key));
        problem(409,()->allocation.confirm(r.task().taskId(),r.assignment().assignmentId(),assignmentTag(done),key()));
        assertEquals(0,count("learning_task_submission"));
    }
    @Test void twoConcurrentPublishesHaveOneWinnerAndOneAssignmentNotification() throws Exception {
        var d=draft(rules(true,0,false),false);
        var p=publication.preview(d.task().taskId(),new PreviewAudienceCommand(PublicationPurpose.PUBLISH,d.task().audience()),taskTag(d),key());
        var results=race(()->publication.apply(d.task().taskId(),new ApplyPreviewCommand(p.previewId(),null),PublicationPurpose.PUBLISH,taskTag(d),key()),
                ()->publication.apply(d.task().taskId(),new ApplyPreviewCommand(p.previewId(),null),PublicationPurpose.PUBLISH,taskTag(d),key()));
        assertEquals(List.of(200,412),results); assertEquals(1,count("learning_task_assignment"));
        assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM outbox_event WHERE topic='learning-task.test'",Integer.class));
    }
    @Test void concurrentSubmissionsDifferentKeysHaveOnePendingAndSameKeyReplays() throws Exception {
        var r=ready(rules(false,1,false),true);
        assertEquals(List.of(200,412),race(()->material(r,"A"),()->material(r,"B")));
        assertEquals(1,count("learning_task_submission"));
        var another=ready(rules(false,1,false),true); String key=key(); var body=new SubmitMaterialCommand("相同",List.of(),null);
        assertEquals(List.of(200,200),race(()->materials.submit(another.task().taskId(),another.assignment().assignmentId(),body,assignmentTag(another),key),
                ()->materials.submit(another.task().taskId(),another.assignment().assignmentId(),body,assignmentTag(another),key)));
        assertEquals(2,count("learning_task_submission"));
    }
    @Test void concurrentReviewersAndRepeatedReviewPreserveExactlyOneDecision() throws Exception {
        var pending=material(ready(rules(false,1,false),true),"材料");
        assertEquals(List.of(200,412),race(()->review(pending,ReviewDecision.APPROVE),()->review(pending,ReviewDecision.REJECT)));
        var current=submissionReads.history(pending.task().taskId(),pending.assignment().assignmentId()).get(0);
        String latest=submissionTag(submissionReads.adminSubmission(current.submissionId()));
        problem(409,()->reviews.review(pending.task().taskId(),pending.assignment().assignmentId(),current.submissionId(),new ReviewSubmissionCommand(ReviewDecision.APPROVE,null),latest,key()));
        assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM learning_task_audit WHERE operation='reviewLearningTaskSubmission'",Integer.class));
    }
    @Test void reviewAndCancelSerializeWithoutRewritingCancelledPendingHistory() throws Exception {
        for(int n=0;n<8;n++) {
            var pending=material(ready(rules(false,1,false),true),"材料");
            List<Integer> results=race(()->review(pending,ReviewDecision.APPROVE),
                    ()->lifecycle.cancel(pending.task().taskId(),"取消",taskTag(pending),key()));
            assertTrue(results.equals(List.of(200,200))||results.equals(List.of(200,412)));
            var mine=assignmentReads.mine(pending.task().taskId(),pending.assignment().assignmentId());
            assertEquals(TaskStatus.CANCELLED,mine.task().status());
            var s=submissionReads.history(pending.task().taskId(),pending.assignment().assignmentId()).get(0);
            assertEquals(s.reviewStatus()==ReviewStatus.APPROVED?AssignmentProgress.COMPLETED:AssignmentProgress.PENDING_REVIEW,mine.assignment().progress());
        }
    }
    @Test void ordinaryRevocationAndSubmissionCompeteOnTheSameParentLock() throws Exception {
        for(int n=0;n<8;n++) {
            var r=ready(rules(false,1,false),true);
            List<Integer> result=race(()->material(r,"提交"),()->allocation.revoke(r.task().taskId(),r.assignment().assignmentId(),new RevokeAssignmentCommand("撤销"),assignmentTag(r),key()));
            assertTrue(result.equals(List.of(200,409))||result.equals(List.of(200,412)));
            var a=assignmentReads.mine(r.task().taskId(),r.assignment().assignmentId()).assignment();
            if(a.allocationStatus()==AllocationStatus.REVOKED) { assertNull(a.firstSubmittedAt()); }
            else { assertEquals(AssignmentProgress.PENDING_REVIEW,a.progress()); }
        }
    }
    @Test void revokedUserIsSkippedByAddAndNoNewAssignmentOrNotificationIsCreated() {
        var r=ready(rules(true,0,false),false);
        allocation.revoke(r.task().taskId(),r.assignment().assignmentId(),new RevokeAssignmentCommand("撤销"),assignmentTag(r),key());
        var p=publication.preview(r.task().taskId(),new PreviewAudienceCommand(PublicationPurpose.ADD,new TaskAudience(List.of(),List.of("42","43"),null,null)),taskTag(r),key());
        assertEquals(1,p.alreadyAssignedCount()); assertEquals(1,p.newAssignmentCount());
        var added=publication.apply(r.task().taskId(),new ApplyPreviewCommand(p.previewId(),"追加"),PublicationPurpose.ADD,taskTag(r),key());
        assertEquals(1,added.addedCount()); assertEquals(1,added.alreadyAssignedCount());
        assertEquals(AllocationStatus.REVOKED,assignmentReads.mine(r.task().taskId(),r.assignment().assignmentId()).assignment().allocationStatus());
        var zero=publication.preview(r.task().taskId(),new PreviewAudienceCommand(PublicationPurpose.ADD,new TaskAudience(List.of(),List.of("42"),null,null)),taskTag(added),key());
        assertEquals("/problems/learning-task-no-recipients",problem(409,()->publication.apply(r.task().taskId(),new ApplyPreviewCommand(zero.previewId(),"追加"),PublicationPurpose.ADD,taskTag(added),key())).getType());
        assertEquals(2,count("learning_task_assignment"));
    }
    @Test void previewExpiresAtFiveMinutesAndMembershipOrTaskVersionChangesInvalidateIt() {
        var d=draft(rules(true,0,false),false);
        var p=publication.preview(d.task().taskId(),new PreviewAudienceCommand(PublicationPurpose.PUBLISH,d.task().audience()),taskTag(d),key());
        at(start.plusMinutes(5));
        problem(409,()->publication.apply(d.task().taskId(),new ApplyPreviewCommand(p.previewId(),null),PublicationPurpose.PUBLISH,taskTag(d),key()));
        at(start);
        provider.resolved=List.of(43L);
        problem(409,()->publication.apply(d.task().taskId(),new ApplyPreviewCommand(p.previewId(),null),PublicationPurpose.PUBLISH,taskTag(d),key()));
        provider.resolved=null;
        var changed=drafts.edit(d.task().taskId(),new EditTaskCommand("新标题",null,false,null,null,null,null,null),taskTag(d));
        problem(409,()->publication.apply(d.task().taskId(),new ApplyPreviewCommand(p.previewId(),null),PublicationPurpose.PUBLISH,taskTag(changed),key()));
        assertEquals(0,count("learning_task_assignment"));
    }
    @Test void missingProvidersAndNotificationFailureRollBackAllBusinessAndRequestFacts() {
        var d=draft(rules(false,1,true),true);
        provider.failure=Dependency.PERSON_RESOLVER;
        problem(503,()->publication.preview(d.task().taskId(),new PreviewAudienceCommand(PublicationPurpose.PUBLISH,d.task().audience()),taskTag(d),key()));
        assertEquals(0,count("learning_task_preview")); provider.failure=null;
        var p=publication.preview(d.task().taskId(),new PreviewAudienceCommand(PublicationPurpose.PUBLISH,d.task().audience()),taskTag(d),key());
        provider.failure=Dependency.NOTIFICATION_ACCEPTANCE; String request=key();
        problem(503,()->publication.apply(d.task().taskId(),new ApplyPreviewCommand(p.previewId(),null),PublicationPurpose.PUBLISH,taskTag(d),request));
        assertEquals(TaskStatus.DRAFT,catalog.get(d.task().taskId()).status()); assertEquals(0,count("learning_task_assignment"));
        assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM outbox_event WHERE topic='learning-task.test'",Integer.class));
        assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM learning_task_request WHERE request_key=?",Integer.class,request));
        provider.failure=null;
        publication.apply(d.task().taskId(),new ApplyPreviewCommand(p.previewId(),null),PublicationPurpose.PUBLISH,taskTag(d),request);
        long assignment=db.queryForObject("SELECT id FROM learning_task_assignment WHERE task_id=?",Long.class,d.task().taskId());
        var r=assignmentReads.mine(d.task().taskId(),assignment);
        problem(503,()->materials.submit(d.task().taskId(),assignment,new SubmitMaterialCommand("附件",List.of(999L),null),assignmentTag(r),key()));
        assertEquals(0,count("learning_task_submission")); assertNull(assignmentReads.mine(d.task().taskId(),assignment).assignment().latestSubmissionId());
        provider.failure=Dependency.CONTENT_SAFETY; problem(503,()->material(r,"安全检查不可用"));
        assertEquals(0,count("learning_task_submission"));
    }
    @Test void rollbackAfterReviewAndCancellationRetainsOriginalFactsAndAllowsSameKeyRecovery() {
        var pending=material(ready(rules(false,1,false),true),"成果"); provider.failure=Dependency.NOTIFICATION_ACCEPTANCE;
        String request=key(); problem(503,()->reviews.review(pending.task().taskId(),pending.assignment().assignmentId(),pending.submission().submissionId(),
                new ReviewSubmissionCommand(ReviewDecision.REJECT,"补充"),submissionTag(pending),request));
        assertEquals(AssignmentProgress.PENDING_REVIEW,assignmentReads.mine(pending.task().taskId(),pending.assignment().assignmentId()).assignment().progress());
        assertNull(assignmentReads.mine(pending.task().taskId(),pending.assignment().assignmentId()).assignment().supplementDeadline());
        problem(503,()->lifecycle.cancel(pending.task().taskId(),"取消",taskTag(pending),key()));
        assertEquals(TaskStatus.PUBLISHED,catalog.get(pending.task().taskId()).status());
        provider.failure=null;
        var rejected=reviews.review(pending.task().taskId(),pending.assignment().assignmentId(),pending.submission().submissionId(),
                new ReviewSubmissionCommand(ReviewDecision.REJECT,"补充"),submissionTag(pending),request);
        assertEquals(AssignmentProgress.REJECTED,rejected.assignment().progress());
    }
    @Test void publicationFailsBeforeAssignmentsWhenOptionalPrivateFilesOrTextSafetyAreUnavailable() {
        var d=draft(rules(true,0,true),false);
        var p=publication.preview(d.task().taskId(),new PreviewAudienceCommand(PublicationPurpose.PUBLISH,d.task().audience()),taskTag(d),key());
        provider.failure=Dependency.PRIVATE_MEDIA;
        assertEquals("PRIVATE_MEDIA",problem(503,()->publication.apply(d.task().taskId(),new ApplyPreviewCommand(p.previewId(),null),PublicationPurpose.PUBLISH,taskTag(d),key())).getMessage());
        assertEquals(0,count("learning_task_assignment")); assertEquals(TaskStatus.DRAFT,catalog.get(d.task().taskId()).status());
        provider.failure=null;
        var text=draft(rules(false,1,false),true);
        var tp=publication.preview(text.task().taskId(),new PreviewAudienceCommand(PublicationPurpose.PUBLISH,text.task().audience()),taskTag(text),key());
        provider.failure=Dependency.CONTENT_SAFETY;
        problem(503,()->publication.apply(text.task().taskId(),new ApplyPreviewCommand(tp.previewId(),null),PublicationPurpose.PUBLISH,taskTag(text),key()));
        assertEquals(0,count("learning_task_assignment"));
        provider.failure=Dependency.AUTHORIZATION;
        problem(503,()->catalog.get(d.task().taskId()));
    }
    @Test void firstDeadlineExtensionReopensOnlyFirstSubmissionAndNeverRecomputesAcceptedFacts() {
        var r=ready(rules(false,1,false),false);
        at(r.task().firstDeadline()); problem(409,()->material(r,"已截止"));
        var changed=lifecycle.deadline(r.task().taskId(),new AdjustDeadlineCommand(start.plusDays(2),"重新开放"),taskTag(r),key());
        var completed=material(r,"重开后的首次提交");
        assertTrue(completed.assignment().onTimeFirstSubmission());
        var submittedAt=completed.assignment().firstSubmittedAt();
        lifecycle.deadline(r.task().taskId(),new AdjustDeadlineCommand(start.plusDays(3),"再次延长"),taskTag(changed),key());
        var actual=assignmentReads.mine(r.task().taskId(),r.assignment().assignmentId());
        assertEquals(submittedAt,actual.assignment().firstSubmittedAt()); assertTrue(actual.assignment().onTimeFirstSubmission());
    }
    @Test void twoConcurrentConfirmationsAndRepeatedSameReviewKeyDoNotDuplicateFacts() throws Exception {
        var r=ready(rules(true,0,false),false);
        assertEquals(List.of(200,412),race(()->allocation.confirm(r.task().taskId(),r.assignment().assignmentId(),assignmentTag(r),key()),
                ()->allocation.confirm(r.task().taskId(),r.assignment().assignmentId(),assignmentTag(r),key())));
        assertEquals(0,count("learning_task_submission"));
        var pending=material(ready(rules(false,1,false),true),"成果"); String key=key(); ReviewSubmissionCommand decision=new ReviewSubmissionCommand(ReviewDecision.APPROVE,null);
        var approved=reviews.review(pending.task().taskId(),pending.assignment().assignmentId(),pending.submission().submissionId(),decision,submissionTag(pending),key);
        assertEquals(approved,reviews.review(pending.task().taskId(),pending.assignment().assignmentId(),pending.submission().submissionId(),decision,"stale",key));
        problem(409,()->reviews.review(pending.task().taskId(),pending.assignment().assignmentId(),pending.submission().submissionId(),new ReviewSubmissionCommand(ReviewDecision.REJECT,"更改审核"),submissionTag(approved),key));
    }
    @Test void cancellationLeavesPendingReviewUntouchedAndRejectsFurtherDecisionsAndSubmissions() {
        var pending=material(ready(rules(true,1,false),true),"待审成果");
        lifecycle.cancel(pending.task().taskId(),"取消",taskTag(pending),key());
        problem(412,()->review(pending,ReviewDecision.REJECT));
        problem(409,()->review(submissionReads.adminSubmission(pending.submission().submissionId()),ReviewDecision.REJECT));
        var after=assignmentReads.mine(pending.task().taskId(),pending.assignment().assignmentId());
        assertEquals(AssignmentProgress.PENDING_REVIEW,after.assignment().progress()); assertEquals("CANCELLED",after.assignment().displayStatus());
        assertEquals(ReviewStatus.PENDING_REVIEW,submissionReads.history(pending.task().taskId(),pending.assignment().assignmentId()).get(0).reviewStatus());
        problem(409,()->material(after,"不再受理")); assertNull(after.assignment().supplementDeadline());
    }
    @Test void zeroPeoplePreviewDoesNotPublishAndSubmissionRelationshipCannotBeSubstituted() {
        var d=draft(rules(true,0,false),false); provider.resolved=List.of();
        var p=publication.preview(d.task().taskId(),new PreviewAudienceCommand(PublicationPurpose.PUBLISH,d.task().audience()),taskTag(d),key());
        assertEquals(0,p.newAssignmentCount());
        problem(409,()->publication.apply(d.task().taskId(),new ApplyPreviewCommand(p.previewId(),null),PublicationPurpose.PUBLISH,taskTag(d),key()));
        assertEquals(TaskStatus.DRAFT,catalog.get(d.task().taskId()).status()); provider.resolved=null;
        var first=material(ready(rules(false,1,false),true),"第一任务");
        var second=ready(rules(false,1,false),true);
        problem(404,()->reviews.review(second.task().taskId(),second.assignment().assignmentId(),first.submission().submissionId(),
                new ReviewSubmissionCommand(ReviewDecision.APPROVE,null),submissionTag(first),key()));
        problem(404,()->assignmentReads.mine(second.task().taskId(),first.assignment().assignmentId()));
    }
    @Test void expiredDraftCanBePreviewedButCannotPublishWithPastDeadlineAndTerminalWritesStayRejected() {
        var d=draft(rules(true,0,false),false); at(d.task().firstDeadline());
        var p=publication.preview(d.task().taskId(),new PreviewAudienceCommand(PublicationPurpose.PUBLISH,d.task().audience()),taskTag(d),key());
        problem(400,()->publication.apply(d.task().taskId(),new ApplyPreviewCommand(p.previewId(),null),PublicationPurpose.PUBLISH,taskTag(d),key()));
        assertEquals(0,count("learning_task_assignment"));
        var r=ready(rules(true,0,false),false);
        var cancelled=lifecycle.cancel(r.task().taskId(),"取消",taskTag(r),key());
        problem(409,()->drafts.edit(r.task().taskId(),new EditTaskCommand("不能编辑",null,false,null,null,null,null,null),taskTag(cancelled)));
        problem(409,()->publication.preview(r.task().taskId(),new PreviewAudienceCommand(PublicationPurpose.ADD,new TaskAudience(List.of(),List.of("43"),null,null)),taskTag(cancelled),key()));
    }
    @Test void realDatabaseUniquenessAndForeignKeysRejectBypassWrites() throws Exception {
        var r=ready(rules(false,1,false),true);
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class,()->db.update(
                "INSERT INTO learning_task_assignment(task_id,user_id,assigned_at,assigned_by) VALUES(?,?,?,9)",r.task().taskId(),42,start));
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class,()->db.update(
                "INSERT INTO learning_task_assignment(task_id,user_id,assigned_at,assigned_by) VALUES(?,?,?,9)",r.task().taskId(),999999,start));
        var pending=material(r,"材料");
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class,()->db.update(
                "INSERT INTO learning_task_submission(task_id,assignment_id,attempt,text,file_ids,submitted_at,review_status,submitted_by_user_id,responsibility_key) VALUES(?,?,2,'duplicate',JSON_ARRAY(),?,'PENDING_REVIEW',42,'ACCOUNT:42')",
                r.task().taskId(),r.assignment().assignmentId(),start));
        var d=draft(rules(true,0,false),false); // two independent connections race on unique task/user.
        assertEquals(List.of(200,409),race(()->directAssignment(d.task().taskId()),()->directAssignment(d.task().taskId())));
        assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM learning_task_assignment WHERE task_id=?",Integer.class,d.task().taskId()));
        assertNotNull(pending.submission());
    }
    TaskWriteResult directAssignment(long taskId) {
        try {
            db.update("INSERT INTO learning_task_assignment(task_id,user_id,assigned_at,assigned_by) VALUES(?,43,?,9)",taskId,start); return null;
        } catch(org.springframework.dao.DuplicateKeyException e) { throw conflict("state-conflict"); }
    }
    @Test void preconditionsAndNoOpDeadlineAndLegacyFixtureArePreserved() {
        var r=ready(rules(true,0,false),false);
        problem(428,()->allocation.confirm(r.task().taskId(),r.assignment().assignmentId(),null,key()));
        problem(400,()->allocation.confirm(r.task().taskId(),r.assignment().assignmentId(),"W/"+assignmentTag(r),key()));
        problem(412,()->allocation.confirm(r.task().taskId(),r.assignment().assignmentId(),"\"old\"",key()));
        int outbox=db.queryForObject("SELECT COUNT(*) FROM outbox_event WHERE topic='learning-task.test'",Integer.class);
        var same=lifecycle.deadline(r.task().taskId(),new AdjustDeadlineCommand(r.task().firstDeadline(),"未变化"),taskTag(r),key());
        assertEquals(r.task().revision(),same.task().revision());
        assertEquals(outbox,db.queryForObject("SELECT COUNT(*) FROM outbox_event WHERE topic='learning-task.test'",Integer.class));
        assertEquals("preserve-before-v38",db.queryForObject("SELECT content FROM post WHERE title='legacy-learning-fixture'",String.class));
    }
    @Test void lockWaitAcrossDeadlineSamplesTimeOnlyAfterParentLock() throws Exception {
        var r=ready(rules(false,1,false),true);
        var tx=new TransactionTemplate(context.getBean(DataSourceTransactionManager.class));
        CountDownLatch locked=new CountDownLatch(1),release=new CountDownLatch(1);
        ExecutorService pool=Executors.newFixedThreadPool(2);
        try {
            Future<?> blocker=pool.submit(()->tx.executeWithoutResult(s->{
                db.queryForObject("SELECT id FROM learning_task WHERE id=? FOR UPDATE",Long.class,r.task().taskId());
                locked.countDown(); try { assertTrue(release.await(10,TimeUnit.SECONDS)); } catch(InterruptedException e) { throw new IllegalStateException(e); }
            }));
            assertTrue(locked.await(5,TimeUnit.SECONDS));
            Future<Integer> submit=pool.submit(()->status(()->material(r,"跨截止等待")));
            at(r.task().firstDeadline()); release.countDown(); blocker.get(10,TimeUnit.SECONDS);
            assertEquals(409,submit.get(10,TimeUnit.SECONDS)); assertEquals(0,count("learning_task_submission"));
        } finally { release.countDown(); pool.shutdownNow(); }
    }
    @Test void previewBindsFullArticleAvailabilityAndLegacyNullBindingIsNeverApplied() {
        var d=draft(rules(true,0,false),false);
        var old=publication.preview(d.task().taskId(),new PreviewAudienceCommand(PublicationPurpose.PUBLISH,d.task().audience()),taskTag(d),key());
        db.update("UPDATE learning_task_preview SET task_etag=NULL WHERE id=?",old.previewId());
        problem(409,()->publication.apply(d.task().taskId(),new ApplyPreviewCommand(old.previewId(),null),PublicationPurpose.PUBLISH,taskTag(d),key()));
        db.update("INSERT INTO article_publisher(id,display_name,updated_by,updated_at) VALUES(1,'lt-domain-publisher',9,?) ON DUPLICATE KEY UPDATE display_name=VALUES(display_name)",start);
        db.update("INSERT INTO article(title,summary,body,plain_text,publisher_id,publish_status,created_by,updated_by,created_at,updated_at) VALUES('lt-domain-article','',JSON_OBJECT(),'',1,'DRAFT',9,9,?,?)",start,start);
        long article=db.queryForObject("SELECT MAX(id) FROM article WHERE title='lt-domain-article'",Long.class);
        db.update("UPDATE learning_task SET article_id=? WHERE id=?",article,d.task().taskId());
        var unavailable=catalog.get(d.task().taskId());
        var preview=publication.preview(d.task().taskId(),new PreviewAudienceCommand(PublicationPurpose.PUBLISH,d.task().audience()),taskTag(unavailable),key());
        provider.publicArticles=Set.of(article);
        var available=catalog.get(d.task().taskId());
        assertTrue(!taskTag(unavailable).equals(taskTag(available)));
        problem(409,()->publication.apply(d.task().taskId(),new ApplyPreviewCommand(preview.previewId(),null),PublicationPurpose.PUBLISH,taskTag(available),key()));
        assertEquals(0,count("learning_task_assignment"));
    }
    List<Integer> race(Supplier<TaskWriteResult> a,Supplier<TaskWriteResult> b) throws Exception {
        ExecutorService pool=Executors.newFixedThreadPool(2); CountDownLatch start=new CountDownLatch(1);
        try {
            Future<Integer> one=pool.submit(()->{ start.await(); return status(a); });
            Future<Integer> two=pool.submit(()->{ start.await(); return status(b); });
            start.countDown(); var results=new ArrayList<>(List.of(one.get(15,TimeUnit.SECONDS),two.get(15,TimeUnit.SECONDS))); Collections.sort(results); return results;
        } finally { pool.shutdownNow(); }
    }
    int status(Supplier<TaskWriteResult> work) { try { work.get(); return 200; } catch(ContractProblemException e) { return e.getStatus().value(); } }

    static class MutableClock extends Clock {
        final AtomicReference<Instant> value=new AtomicReference<>();
        public ZoneId getZone() { return ZoneOffset.UTC; }
        public Clock withZone(ZoneId zone) { return this; }
        public Instant instant() { return value.get(); }
    }
    /** TEST ONLY. Does not claim personnel, authorization, private storage or notification integration. */
    static class TestProviders implements TestTaskPorts {
        interface FileBinding {void bind(long user,long assignment,long submission,List<Long> files,TaskRequirements requirements);}
        volatile FileBinding fileBinding;
        final JdbcTemplate db;
        volatile Dependency failure;
        volatile List<Long> resolved;
        volatile long user=42;
        volatile Set<Long> publicArticles=Set.of();
        volatile Set<Long> unavailableUsers=Set.of();
        volatile List<TaskNotice> lastNotices=List.of();
        volatile Runnable safetyHook;
        TestProviders(JdbcTemplate db) { this.db=db; }
        // This fixture proves the old state machine; current scope/provider checks use separate full application tests.
        public TaskReadScope reviewableTasks(){return readableTasks();}
        public void creationTarget(long actor,cn.jualn.miniapp.module.authorization.model.UnifiedModels.Target target){}
        public String audienceVersion(long actor,long task) {return "explicit-synthetic-account-fixture";}
        public String own(long actor,AssignmentSubject subject) {if(!"ACCOUNT".equals(subject.type()) || !Long.toString(actor).equals(subject.userId())) throw LearningTaskProblems.missing();return null;}
        public TaskRecipient recipient(AssignmentSubject subject) {long user=Long.parseLong(subject.userId());return new TaskRecipient(subject,user,null,unavailableUsers.contains(user)?"ACCOUNT_UNAVAILABLE":"AVAILABLE");}
        public List<TaskRecipient> resolve(long actor,long task,TaskAudience audience){return resolve(actor,audience);}
        public void finish(long actor,boolean user){}
        public long authorize(TaskAction action,Long task,Long owner) {
            fail(Dependency.AUTHORIZATION);
            return action==TaskAction.MY_READ||action==TaskAction.SUBMIT||action==TaskAction.CONFIRM?user:9;
        }
        public List<TaskRecipient> resolve(long actor,TaskAudience audience) { fail(Dependency.PERSON_RESOLVER); return (resolved==null?audience.accountUserIds().stream().map(Long::valueOf).toList():resolved).stream().map(user->recipient(AssignmentSubject.account(user))).toList(); }
        public TaskReadScope readableTasks() { return new TaskReadScope(db.queryForList("SELECT id FROM learning_task WHERE created_by=9",Long.class)); }
        public java.util.Set<Long> publiclyVisibleArticles(java.util.Set<Long> ids) { return publicArticles; }
        public void article(long actor,long article) { throw conflict("resource-unavailable"); }
        public void textSafety(long actor,String text) { if(safetyHook!=null) { safetyHook.run(); } fail(Dependency.CONTENT_SAFETY); }
        public void publicationCapabilities(TaskRequirements requirements) {
            if(requirements.maximumFiles()>0) { fail(Dependency.PRIVATE_MEDIA); }
            if(requirements.minimumTextLength()>0) { fail(Dependency.CONTENT_SAFETY); }
        }
        public void bindPrivateFiles(long user,long assignment,long submission,List<Long> files,TaskRequirements r) {if(fileBinding!=null) {fileBinding.bind(user,assignment,submission,files,r);return;} throw unavailable(Dependency.PRIVATE_MEDIA); }
        public void accept(List<TaskNotice> notices) {
            lastNotices=List.copyOf(notices);
            for(TaskNotice n:notices) { db.update(
                "INSERT INTO outbox_event(message_id,topic,schema_version,aggregate_type,aggregate_id,payload,status,next_attempt_at) VALUES(?,'learning-task.test',1,'LEARNING_TASK',?,JSON_OBJECT('occurrence',?,'type',?),'PENDING',?)",
                UUID.randomUUID().toString().replace("-",""),Long.toString(n.taskId()),n.occurrence(),n.type(),LocalDateTime.of(2026,10,14,10,0)); }
            fail(Dependency.NOTIFICATION_ACCEPTANCE); // deliberate failure AFTER local durable writes.
        }
        public void reconcile(long task,LocalDateTime now) { fail(Dependency.NOTIFICATION_ACCEPTANCE); }
        void fail(Dependency d) { if(failure==d) { throw unavailable(d); } }
    }
    @TestConfiguration @EnableTransactionManagement
    @MapperScan("cn.jualn.miniapp.module.learningtask.mapper")
    @Import(LearningTaskUseCases.class)
    static class Config {
        @Bean DataSource dataSource() {
            String url=System.getProperty("event.test.jdbcUrl");
            if(url==null||!url.matches("jdbc:mysql://127[.]0[.]0[.]1:[0-9]+/learning_task_test")) { throw new IllegalArgumentException("Disposable LearningTask DB only"); }
            return new DriverManagerDataSource(url+"?sslMode=DISABLED&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai","root","");
        }
        @Bean JdbcTemplate jdbc(DataSource ds) { return new JdbcTemplate(ds); }
        @Bean DataSourceTransactionManager transactions(DataSource ds) { return new DataSourceTransactionManager(ds); }
        @Bean ObjectMapper json() { return new ObjectMapper().findAndRegisterModules(); }
        @Bean(name="applicationClock") MutableClock clock() { return new MutableClock(); }
        @Bean TestProviders providers(JdbcTemplate db) { return new TestProviders(db); }
        @Bean cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal adminAudit() {return org.mockito.Mockito.mock(cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal.class);}
        @Bean LearningTaskSubmitterSummaryReader summaries() {
            var summaries=org.mockito.Mockito.mock(LearningTaskSubmitterSummaryReader.class);
            org.mockito.Mockito.when(summaries.read(org.mockito.ArgumentMatchers.any())).thenReturn(new SubmitterSummary("UNAVAILABLE",null));return summaries;
        }
        @Bean SqlSessionFactory sessions(DataSource ds) throws Exception {
            var factory=new MybatisSqlSessionFactoryBean(); factory.setDataSource(ds);
            var config=new MybatisConfiguration(); config.setMapUnderscoreToCamelCase(true); factory.setConfiguration(config);
            factory.setMapperLocations(new PathMatchingResourcePatternResolver().getResources("classpath*:mapper/Learning*.xml"));
            return factory.getObject();
        }
    }
}
