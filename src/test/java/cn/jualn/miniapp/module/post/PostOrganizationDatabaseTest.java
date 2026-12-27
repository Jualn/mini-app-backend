package cn.jualn.miniapp.module.post;

import cn.jualn.miniapp.common.context.UserContext;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.exception.GlobalExceptionHandler;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.audit.api.AuditReservationResult;
import cn.jualn.miniapp.module.audit.mapper.ContentAuditLogMapper;
import cn.jualn.miniapp.module.audit.api.AuditReservationService;
import cn.jualn.miniapp.module.comment.service.author.CreateCommentCommand;
import cn.jualn.miniapp.module.comment.service.query.CommentListQuery;
import cn.jualn.miniapp.module.comment.web.CommentController;
import cn.jualn.miniapp.module.comment.web.CommentConverter;
import cn.jualn.miniapp.module.comment.mapper.CommentMapper;
import cn.jualn.miniapp.module.comment.service.article.ArticleComments;
import cn.jualn.miniapp.module.comment.service.author.CommentService;
import cn.jualn.miniapp.module.comment.service.mentor.PostQaCommentPolicy;
import cn.jualn.miniapp.module.comment.service.author.CommentServiceImpl;
import cn.jualn.miniapp.module.interact.service.like.InteractionLikeQueries;
import cn.jualn.miniapp.module.interact.service.count.InteractionCounts;
import cn.jualn.miniapp.module.media.TestMediaService;
import cn.jualn.miniapp.module.media.model.MediaType;
import cn.jualn.miniapp.module.post.api.MentorQualification;
import cn.jualn.miniapp.module.post.api.PostSafetyChecks;
import cn.jualn.miniapp.module.post.mapper.PostMapper;
import cn.jualn.miniapp.module.post.mapper.PostOrganizationMapper;
import cn.jualn.miniapp.module.post.model.PostTopic;
import cn.jualn.miniapp.module.post.model.PostType;
import cn.jualn.miniapp.module.post.service.PostCursorCodec;
import cn.jualn.miniapp.module.post.service.PostRepresentationTags;
import cn.jualn.miniapp.module.post.service.author.CreatePostCommand;
import cn.jualn.miniapp.module.post.service.author.EditPostCommand;
import cn.jualn.miniapp.module.post.service.author.PostEditingService;
import cn.jualn.miniapp.module.post.service.author.PostService;
import cn.jualn.miniapp.module.post.service.author.PostServiceImpl;
import cn.jualn.miniapp.module.post.service.community.CommunitySubmissions;
import cn.jualn.miniapp.module.post.service.dictionary.PostDictionaryAuthorization;
import cn.jualn.miniapp.module.post.service.dictionary.PostOrganizationService;
import cn.jualn.miniapp.module.post.service.dictionary.SavePostDictionaryCommand;
import cn.jualn.miniapp.module.post.service.governance.PostAuditCallback;
import cn.jualn.miniapp.module.post.service.mentor.PostCommentPermissions;
import cn.jualn.miniapp.module.post.service.personal.SavedPosts;
import cn.jualn.miniapp.module.post.service.query.PostFeedPage;
import cn.jualn.miniapp.module.post.service.query.PostFeedQuery;
import cn.jualn.miniapp.module.post.service.query.PostProjectionMapper;
import cn.jualn.miniapp.module.post.web.PostController;
import cn.jualn.miniapp.module.post.web.PostConverter;
import cn.jualn.miniapp.module.post.web.PostNoStoreFilter;
import cn.jualn.miniapp.module.post.web.dictionary.PostDictionaryController;
import cn.jualn.miniapp.module.subject.service.SubjectExistenceService;
import cn.jualn.miniapp.module.user.model.UserBrief;
import cn.jualn.miniapp.module.user.service.profile.PublicProfiles;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.apache.ibatis.session.SqlSessionFactory;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mapstruct.factory.Mappers;
import org.mybatis.spring.mapper.MapperFactoryBean;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** MySQL migration, SQL, transaction proxies and MVC are real. Identity/safety/media providers are doubles. */
@EnabledIfSystemProperty(named="event.test.jdbcUrl",matches="jdbc:mysql://127[.]0[.]0[.]1:[0-9]+/post_organization_test")
class PostOrganizationDatabaseTest {
    static String url;
    static long academicCategoryId;
    static final List<Map<String,Object>> responses=new ArrayList<>();
    AnnotationConfigApplicationContext context;
    JdbcTemplate jdbc; cn.jualn.miniapp.module.post.service.query.PostQueries postQueries; cn.jualn.miniapp.module.comment.service.query.CommentQueries commentQueries; PostService posts; PostEditingService edits; PostOrganizationService dictionaries;
    CommentService comments; MentorQualification qualification; PostSafetyChecks safety; MockMvc mvc;

    @BeforeAll static void migrateUpgradeAndReplay() {
        url=System.getProperty("event.test.jdbcUrl");
        if(!url.matches("jdbc:mysql://127[.]0[.]0[.]1:[0-9]+/post_organization_test")) { throw new IllegalArgumentException("Disposable schema only"); }
        String options="?sslMode=DISABLED&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai";
        var admin=new JdbcTemplate(new DriverManagerDataSource(url.replace("/post_organization_test","/mysql")+options,"root",""));
        admin.execute("CREATE DATABASE post_organization_test");
        admin.execute("CREATE DATABASE post_organization_replay");
        var baseline=Flyway.configure().dataSource(url+options,"root","").target("39").load(); baseline.migrate();baseline.validate();
        var db=new JdbcTemplate(new DriverManagerDataSource(url+options,"root",""));
        db.update("INSERT INTO post(id,user_id,title,content,status,audit_status,like_count,comment_count) VALUES(1,42,'legacy','legacy body',2,1,7,2)");
        db.update("INSERT INTO comment(id,target_type,target_id,user_id,content,status,audit_status) VALUES(1,1,1,43,'legacy comment',1,1)");
        db.update("INSERT INTO like_record(user_id,target_type,target_id) VALUES(43,1,1)");
        var before=db.queryForMap("SELECT user_id,title,content,status,audit_status,like_count,comment_count,created_at,updated_at FROM post WHERE id=1");
        var dictionaryBaseline=Flyway.configure().dataSource(url+options,"root","").target("133").load();
        dictionaryBaseline.migrate();dictionaryBaseline.validate();
        academicCategoryId=db.queryForObject("SELECT id FROM post_category WHERE code='ACADEMIC'",Long.class);
        db.update("INSERT INTO topic(code,name,status,display_order,revision) VALUES('RETIRE_CODE_SAMPLE','retained topic','INACTIVE',7,4)");
        long retainedTopicId=db.queryForObject("SELECT id FROM topic WHERE code='RETIRE_CODE_SAMPLE'",Long.class);
        db.update("INSERT INTO post(id,user_id,title,content,status,audit_status,post_type,category_id) VALUES(2,42,'migration sample','migration sample',2,1,'MENTOR_QA',?)",academicCategoryId);
        db.update("INSERT INTO post_topic(post_id,topic_id,position) VALUES(2,?,0)",retainedTopicId);
        var categoriesBefore=db.queryForList("SELECT id,name,status,display_order,revision FROM post_category ORDER BY id");
        var topicsBefore=db.queryForList("SELECT id,name,status,display_order,revision FROM topic ORDER BY id");
        var typesBefore=db.queryForList("SELECT category_id,post_type FROM post_category_type ORDER BY category_id,post_type");
        var upgrade=Flyway.configure().dataSource(url+options,"root","").load();upgrade.migrate();upgrade.validate();
        assertEquals(categoriesBefore,db.queryForList("SELECT id,name,status,display_order,revision FROM post_category ORDER BY id"));
        assertEquals(topicsBefore,db.queryForList("SELECT id,name,status,display_order,revision FROM topic ORDER BY id"));
        assertEquals(typesBefore,db.queryForList("SELECT category_id,post_type FROM post_category_type ORDER BY category_id,post_type"));
        assertEquals(academicCategoryId,db.queryForObject("SELECT category_id FROM post WHERE id=2",Long.class));
        assertEquals(retainedTopicId,db.queryForObject("SELECT topic_id FROM post_topic WHERE post_id=2 AND position=0",Long.class));
        assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name IN('post_category','topic') AND column_name='code'",Integer.class));
        // Remove only the migration sample, leaving the independent legacy fixture untouched.
        db.update("DELETE FROM post_topic WHERE post_id=2");
        db.update("DELETE FROM post WHERE id=2");
        db.update("DELETE FROM topic WHERE id=?",retainedTopicId);
        assertEquals(before,db.queryForMap("SELECT user_id,title,content,status,audit_status,like_count,comment_count,created_at,updated_at FROM post WHERE id=1"));
        assertEquals("NORMAL",db.queryForObject("SELECT post_type FROM post WHERE id=1",String.class));
        assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM comment WHERE id=1",Integer.class));
        assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM like_record WHERE target_id=1",Integer.class));
        var replay=Flyway.configure().dataSource(url.replace("post_organization_test","post_organization_replay")+options,"root","").load();replay.migrate();replay.validate();
    }
    @BeforeEach void setup() {
        context=new AnnotationConfigApplicationContext(Config.class);
        jdbc=new JdbcTemplate(context.getBean(DataSource.class)); posts=context.getBean(PostService.class);postQueries=context.getBean(cn.jualn.miniapp.module.post.service.query.PostQueries.class);commentQueries=context.getBean(cn.jualn.miniapp.module.comment.service.query.CommentQueries.class); edits=context.getBean(PostEditingService.class);
        dictionaries=context.getBean(PostOrganizationService.class);comments=context.getBean(CommentService.class);
        qualification=context.getBean(MentorQualification.class);safety=context.getBean(PostSafetyChecks.class);
        when(qualification.evaluate(anyLong())).thenReturn(new MentorQualification.Decision(MentorQualification.State.UNAVAILABLE,null));
        when(qualification.forWrite(anyLong())).thenAnswer(i->qualification.evaluate(i.getArgument(0)));
        UserContext.setUserId(42L);
        mvc=MockMvcBuilders.standaloneSetup(new PostController(posts, context.getBean(cn.jualn.miniapp.module.post.service.community.PostCommunityService.class), postQueries, context.getBean(cn.jualn.miniapp.module.media.TestMediaService.class), context.getBean(PostConverter.class), edits,org.mockito.Mockito.mock(cn.jualn.miniapp.module.post.service.growth.GrowthRecordAccess.class),org.mockito.Mockito.mock(cn.jualn.miniapp.module.post.service.growth.GrowthRecordService.class)),new PostDictionaryController(dictionaries),new cn.jualn.miniapp.module.post.web.dictionary.AdminPostDictionaryController(dictionaries,context.getBean(PostDictionaryAuthorization.class)),new CommentController(context.getBean(cn.jualn.miniapp.module.comment.service.community.CommentThreads.class), comments, context.getBean(cn.jualn.miniapp.module.comment.service.community.CommunityCommentService.class), context.getBean(cn.jualn.miniapp.module.post.service.access.PostPublicAccess.class), commentQueries, context.getBean(cn.jualn.miniapp.module.media.TestMediaService.class), context.getBean(CommentConverter.class)))
                .setControllerAdvice(new GlobalExceptionHandler()).addFilters(new PostNoStoreFilter())
                .setMessageConverters(new MappingJackson2HttpMessageConverter(context.getBean(ObjectMapper.class))).build();
    }
    @AfterEach void close() {UserContext.clear();if(context!=null){ context.close(); }}
    @AfterAll static void saveResponses() throws Exception {
        java.nio.file.Files.writeString(java.nio.file.Path.of("target/post-contract-responses.json"),new ObjectMapper().writeValueAsString(responses));
    }
    void capture(String schema,org.springframework.test.web.servlet.MvcResult result) throws Exception {
        responses.add(Map.of("schema",schema,"status",result.getResponse().getStatus(),"body",context.getBean(ObjectMapper.class).readTree(result.getResponse().getContentAsString())));
    }
    long category() {return academicCategoryId;}
    long topic(String name) {return ((PostTopic)dictionaries.create(false,new SavePostDictionaryCommand(name,null,null,null,Set.of("name")),9).value()).id();}
    long post(boolean qa,List<Long> topics) {
        var value=posts.createPost(CreatePostCommand.builder().content("test body").postType(qa?PostType.MENTOR_QA:PostType.NORMAL).categoryId(qa?category():null).topicIds(topics).build());
        jdbc.update("UPDATE post SET audit_status=1 WHERE id=?",value.getId());return value.getId();
    }
    EditPostCommand change(String text) {return new EditPostCommand(null,text,null,null,null,Set.of("content"));}
    CreateCommentCommand comment(long post,Long root,Long reply) {
        var c=new CreateCommentCommand();c.setTargetType(TargetType.POST);c.setTargetId(post);c.setParentId(root);c.setReplyToCommentId(reply);c.setContent("answer");return c;
    }
    long visibleAnswer(long post) {
        jdbc.update("INSERT INTO comment(target_type,target_id,user_id,content,status,audit_status,mentor_evidence) VALUES(1,?,77,'mentor answer',1,1,'trusted:test:77')",post);
        return jdbc.queryForObject("SELECT MAX(id) FROM comment WHERE target_id=?",Long.class,post);
    }
    @Test void defaultNormalAndExplicitAllHaveStableDeduplicatedPagination() {
        long t1=topic("FEED_A"),t2=topic("FEED_B");long normal=post(false,List.of(t1,t2));long qa=post(true,List.of(t1,t2));
        var query=new PostFeedQuery();query.setTopicId(t1);query.setPageSize(1);
        var first=(PostFeedPage)postQueries.pagePost(query);assertEquals(normal,first.getList().get(0).getId());assertNotNull(first.getCursor());
        query.setCursor(first.getCursor());var next=postQueries.pagePost(query);assertTrue(next.getList().stream().noneMatch(p->p.getId()==normal));
        query.setPostType("ALL");assertEquals(400,assertThrows(ContractProblemException.class,()->postQueries.pagePost(query)).getStatus().value());
        query.setCursor(null);assertEquals(qa,postQueries.pagePost(query).getList().get(0).getId());
        query.setLastId(qa);assertThrows(ContractProblemException.class,()->postQueries.pagePost(query));
    }
    @Test void invalidCategoryAndTopicsLeaveNoPartialPost() {
        int before=jdbc.queryForObject("SELECT COUNT(*) FROM post",Integer.class);
        assertThrows(ContractProblemException.class,()->posts.createPost(CreatePostCommand.builder().content("qa").postType(PostType.MENTOR_QA).build()));
        assertThrows(ContractProblemException.class,()->posts.createPost(CreatePostCommand.builder().content("qa").postType(PostType.MENTOR_QA).categoryId(999999L).build()));
        long topic=topic("LIMIT_A");
        assertThrows(ContractProblemException.class,()->post(false,List.of(topic,topic)));
        assertThrows(ContractProblemException.class,()->post(false,List.of(topic,topic+1,topic+2,topic+3)));
        assertEquals(before,jdbc.queryForObject("SELECT COUNT(*) FROM post",Integer.class));
    }
    @Test void disabledHistoryRemainsReadableButExplicitResubmissionFails() {
        long t=topic("HISTORY_A"),id=post(true,List.of(t));
        var old=dictionaries.get(false,t);dictionaries.edit(false,t,new SavePostDictionaryCommand(null,"INACTIVE",null,null,Set.of("status")),old.etag(),9);
        assertEquals("INACTIVE",postQueries.getPostDetail(id).getTopics().get(0).status());
        var before=edits.get(id);var changed=edits.edit(id,change("new text"),before.etag());assertEquals(List.of(t),changed.value().topicIds());
        assertThrows(ContractProblemException.class,()->edits.edit(id,new EditPostCommand(null,null,null,List.of(t),null,Set.of("topicIds")),changed.etag()));
        var cat=dictionaries.get(true,category());
        assertThrows(ContractProblemException.class,()->dictionaries.edit(true,category(),new SavePostDictionaryCommand(null,null,null,List.of("NORMAL"),Set.of("postTypes")),cat.etag(),9));
    }
    @Test void safetyRejectionUnavailableAndConcurrentChangePreserveEffectiveContent() {
        long id=post(false,List.of());var before=edits.get(id);
        doThrow(PostProblems.problem(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY,"post-content-rejected","rejected")).when(safety).check(anyLong(),anyLong(),any(),any());
        assertEquals(422,assertThrows(ContractProblemException.class,()->edits.edit(id,change("rejected"),before.etag())).getStatus().value());
        assertEquals(before,edits.get(id));reset(safety);
        doThrow(PostProblems.problem(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,"post-safety-check-unavailable","unavailable")).when(safety).check(anyLong(),anyLong(),any(),any());
        assertEquals(503,assertThrows(ContractProblemException.class,()->edits.edit(id,change("unavailable"),before.etag())).getStatus().value());reset(safety);
        doAnswer(i->{jdbc.update("UPDATE post SET content='concurrent',revision=revision+1 WHERE id=?",id);return null;}).when(safety).check(anyLong(),anyLong(),any(),any());
        assertEquals(412,assertThrows(ContractProblemException.class,()->edits.edit(id,change("losing edit"),before.etag())).getStatus().value());
        assertEquals("concurrent",edits.get(id).value().content());
    }
    @Test void httpEditEnforcesAuthorStrongTagsAndPatchSemantics() throws Exception {
        long id=post(false,List.of());var before=edits.get(id);
        mvc.perform(get("/v1/post/{id}",id).param("view","edit")).andExpect(status().isOk()).andExpect(header().string("ETag",before.etag())).andExpect(jsonPath("content").value("test body"));
        mvc.perform(patch("/v1/post/{id}",id).contentType("application/json").content("{\"content\":\"new\"}")).andExpect(status().isPreconditionRequired());
        for(String tag:List.of("*","W/"+before.etag(),before.etag()+","+before.etag(),""))
            { mvc.perform(patch("/v1/post/{id}",id).header("If-Match",tag).contentType("application/json").content("{\"content\":\"new\"}")).andExpect(status().isBadRequest()).andExpect(jsonPath("errors[0].code").value("INVALID_ETAG")); }
        mvc.perform(patch("/v1/post/{id}",id).header("If-Match",before.etag()).contentType("application/json").content("{\"title\":null,\"content\":\"new\"}")).andExpect(status().isOk()).andExpect(jsonPath("content").value("new"));
        mvc.perform(patch("/v1/post/{id}",id).header("If-Match",before.etag()).contentType("application/json").content("{\"content\":\"stale\"}")).andExpect(status().isPreconditionFailed());
        mvc.perform(patch("/v1/post/{id}",id).header("If-Match",edits.get(id).etag()).contentType("application/json").content("{\"postType\":\"MENTOR_QA\"}")).andExpect(status().isConflict());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/v1/post/{id}",id).contentType("application/json").content("{}" )).andExpect(status().isMethodNotAllowed());
        UserContext.setUserId(99L);mvc.perform(get("/v1/post/{id}",id).param("view","edit")).andExpect(status().isForbidden());
    }
    @Test void qualificationUnavailableAndReliableIneligibleAreDifferentAndAdminIsNotMentor() {
        long id=post(true,List.of());
        assertEquals(503,assertThrows(ContractProblemException.class,()->comments.createComment(comment(id,null,null))).getStatus().value());
        when(qualification.evaluate(anyLong())).thenReturn(new MentorQualification.Decision(MentorQualification.State.INELIGIBLE,null));
        assertEquals(403,assertThrows(ContractProblemException.class,()->comments.createComment(comment(id,null,null))).getStatus().value());
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM comment WHERE target_id=?",Integer.class,id));
    }
    @Test void trustedAnswerAndAuthorFollowUpDoNotDependOnAuthorQualification() {
        long id=post(true,List.of());long root=visibleAnswer(id);
        var c=comment(id,root,root);long followup=comments.createComment(c);
        assertEquals(77L,jdbc.queryForObject("SELECT reply_to_uid FROM comment WHERE id=?",Long.class,followup));
        assertEquals(root,jdbc.queryForObject("SELECT reply_to_comment_id FROM comment WHERE id=?",Long.class,followup));
        assertNull(jdbc.queryForObject("SELECT mentor_evidence FROM comment WHERE id=?",String.class,followup));
        jdbc.update("UPDATE comment SET status=1 WHERE id=?",followup);
        UserContext.setUserId(88L);when(qualification.evaluate(88)).thenReturn(new MentorQualification.Decision(MentorQualification.State.VALID,"trusted:test:88"));
        long reply=comments.createComment(comment(id,root,followup));assertEquals("trusted:test:88",jdbc.queryForObject("SELECT mentor_evidence FROM comment WHERE id=?",String.class,reply));
        UserContext.setUserId(42L);assertEquals(400,assertThrows(ContractProblemException.class,()->comments.createComment(comment(id,root,followup))).getStatus().value());
    }
    @Test void crossPostCrossRootSpoofedUidAndSecondLevelParentAreRejected() {
        long id=post(true,List.of()),other=post(true,List.of());long root=visibleAnswer(id),foreign=visibleAnswer(other),otherRoot=visibleAnswer(id);
        assertEquals(400,assertThrows(ContractProblemException.class,()->comments.createComment(comment(id,root,foreign))).getStatus().value());
        assertEquals(400,assertThrows(ContractProblemException.class,()->comments.createComment(comment(id,root,otherRoot))).getStatus().value());
        var spoof=comment(id,root,root);spoof.setReplyToUid(99L);assertThrows(ContractProblemException.class,()->comments.createComment(spoof));
        long reply=comments.createComment(comment(id,root,root));jdbc.update("UPDATE comment SET status=1 WHERE id=?",reply);
        assertThrows(ContractProblemException.class,()->comments.createComment(comment(id,reply,root)));
        assertEquals(400,assertThrows(ContractProblemException.class,()->comments.createComment(comment(id,root,null))).getStatus().value());
    }
    @Test void normalCommentKeepsLegacyUidAndInvisiblePostCannotBeCommentedOrRead() {
        long id=post(false,List.of()),root=visibleAnswer(id);var c=comment(id,root,null);c.setReplyToUid(93L);
        long reply=comments.createComment(c);assertEquals(93L,jdbc.queryForObject("SELECT reply_to_uid FROM comment WHERE id=?",Long.class,reply));
        jdbc.update("UPDATE post SET audit_status=2 WHERE id=?",id);
        assertThrows(ContractProblemException.class,()->comments.createComment(comment(id,null,null)));
        var query=new CommentListQuery();query.setTargetType(TargetType.POST);query.setTargetId(id);assertThrows(ContractProblemException.class,()->commentQueries.pageComment(query));
    }
    @Test void staleCreationAuditCallbackCannotOverwriteCheckedEdit() {
        long id=post(false,List.of());edits.edit(id,change("checked new text"),edits.get(id).etag());
        context.getBean(PostAuditCallback.class).onReject(id,1L,"late rejection");
        assertEquals("checked new text",postQueries.getPostDetail(id).getContent());
    }
    @Test void twoWritersWithSameTagOnlyOneCommits() throws Exception {
        long id=post(false,List.of());String tag=edits.get(id).etag();var checked=new CountDownLatch(1);var release=new CountDownLatch(1);
        doAnswer(i->{if(((String)i.getArgument(2)).contains("slow")) {checked.countDown();assertTrue(release.await(10,TimeUnit.SECONDS));}return null;}).when(safety).check(anyLong(),anyLong(),any(),any());
        var executor=Executors.newSingleThreadExecutor();
        try {
            var losing=executor.submit(()->{UserContext.setUserId(42L);try{return assertThrows(ContractProblemException.class,()->edits.edit(id,change("slow edit"),tag)).getStatus().value();}finally{UserContext.clear();}});
            assertTrue(checked.await(10,TimeUnit.SECONDS));edits.edit(id,change("winner"),tag);release.countDown();
            assertEquals(412,losing.get(10,TimeUnit.SECONDS));assertEquals("winner",edits.get(id).value().content());
        } finally {release.countDown();executor.shutdownNow();}
    }
    @Test void failedMediaBindingRollsBackPostAndAllTopicLinks() {
        long t=topic("ROLLBACK_A");int before=jdbc.queryForObject("SELECT COUNT(*) FROM post",Integer.class);
        doThrow(new IllegalStateException("synthetic binding failure")).when(context.getBean(TestMediaService.class)).replaceAttachments(any());
        var c=CreatePostCommand.builder().content("transaction").topicIds(List.of(t)).attachmentItems(List.of(cn.jualn.miniapp.module.media.model.attachment.AttachmentDeclaration.builder().type(MediaType.IMAGE).url("https://cdn.example/img").objectKey("post/upload/42/img").build())).build();
        assertThrows(IllegalStateException.class,()->posts.createPost(c));
        assertEquals(before,jdbc.queryForObject("SELECT COUNT(*) FROM post",Integer.class));assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM post_topic WHERE topic_id=?",Integer.class,t));
    }
    @Test void disableSerializesWithNewAssociations() throws Exception {
        long t=topic("RACE_A");var locked=new CountDownLatch(1);var release=new CountDownLatch(1);var executor=Executors.newFixedThreadPool(2);
        try {
            var disable=executor.submit(()->new org.springframework.transaction.support.TransactionTemplate(context.getBean(org.springframework.transaction.PlatformTransactionManager.class)).execute(status->{
                context.getBean(PostOrganizationMapper.class).lockTopic(t);locked.countDown();
                try {assertTrue(release.await(10,TimeUnit.SECONDS));}catch(InterruptedException e){Thread.currentThread().interrupt();throw new IllegalStateException(e);}
                jdbc.update("UPDATE topic SET status='INACTIVE',revision=revision+1 WHERE id=?",t);return true;
            }));
            assertTrue(locked.await(10,TimeUnit.SECONDS));
            var creation=executor.submit(()->{UserContext.setUserId(42L);try{return assertThrows(ContractProblemException.class,()->post(false,List.of(t))).getType();}finally{UserContext.clear();}});
            release.countDown();assertTrue(disable.get(10,TimeUnit.SECONDS));assertEquals("/problems/post-topic-invalid",creation.get(10,TimeUnit.SECONDS));
            assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM post_topic WHERE topic_id=?",Integer.class,t));
        } finally {release.countDown();executor.shutdownNow();}
    }
    @Test void dictionaryTagsConflictsAuditAndQueryBindingAreEnforced() {
        long t=topic("DICTIONARY_A");var before=dictionaries.get(false,t);
        var rename=new SavePostDictionaryCommand("renamed",null,null,null,Set.of("name"));
        assertEquals(428,assertThrows(ContractProblemException.class,()->dictionaries.edit(false,t,rename,null,9)).getStatus().value());
        var after=dictionaries.edit(false,t,rename,before.etag(),9);assertNotEquals(before.etag(),after.etag());
        assertEquals(412,assertThrows(ContractProblemException.class,()->dictionaries.edit(false,t,rename,before.etag(),9)).getStatus().value());
        assertNotEquals(t,topic("renamed"),"Names are not a unique identifier; independent IDs remain distinct");
        assertEquals(2,jdbc.queryForObject("SELECT COUNT(*) FROM admin_operation_log WHERE target_type='topic' AND target_id=?",Integer.class,t));
        var page=dictionaries.categories("ACTIVE","MENTOR_QA",null,1);assertNotNull(page.nextCursor());
        assertThrows(ContractProblemException.class,()->dictionaries.categories("ALL","MENTOR_QA",page.nextCursor(),1));
        assertEquals(1,dictionaries.categories("ACTIVE","MENTOR_QA",page.nextCursor(),1).items().size());
    }
    @Test void notificationUsesTrustedConcreteReplyRecipientAfterAuditOnly() {
        long id=post(true,List.of());var notifier=context.getBean(cn.jualn.miniapp.module.notify.api.NotifyService.class);var callback=context.getBean(cn.jualn.miniapp.module.comment.service.publication.CommentAuditCallback.class);
        UserContext.setUserId(77L);when(qualification.evaluate(77L)).thenReturn(new MentorQualification.Decision(MentorQualification.State.VALID,"trusted:test:77"));
        long root=comments.createComment(comment(id,null,null));verifyNoInteractions(notifier);
        callback.activateCommentAfterAuditPass(root);callback.activateCommentAfterAuditPass(root);
        assertEquals(1,jdbc.queryForObject("SELECT comment_count FROM post WHERE id=?",Integer.class,id));
        UserContext.setUserId(42L);long followup=comments.createComment(comment(id,root,root));callback.activateCommentAfterAuditPass(followup);
        UserContext.setUserId(88L);when(qualification.evaluate(88L)).thenReturn(new MentorQualification.Decision(MentorQualification.State.VALID,"trusted:test:88"));
        long reply=comments.createComment(comment(id,root,followup));callback.activateCommentAfterAuditPass(reply);
        var payloads=org.mockito.ArgumentCaptor.forClass(cn.jualn.miniapp.module.notify.payload.NotifyPayload.class);verify(notifier,times(3)).processNotificationPayload(payloads.capture());
        assertEquals(List.of(42L,77L,42L),payloads.getAllValues().stream().map(p->p.getReceiverId()).toList());
        assertEquals(3,jdbc.queryForObject("SELECT comment_count FROM post WHERE id=?",Integer.class,id));
        assertEquals(2,jdbc.queryForObject("SELECT reply_count FROM comment WHERE id=?",Integer.class,root));
    }
    @Test void actualResponsesConformToCanonicalSchemasAndHaveDynamicReplyPermissions() throws Exception {
        long id=post(true,List.of()),root=visibleAnswer(id);long reply=comments.createComment(comment(id,root,root));jdbc.update("UPDATE comment SET status=1 WHERE id=?",reply);
        capture("PostResult",mvc.perform(get("/v1/post/{id}",id)).andExpect(status().isOk()).andExpect(jsonPath("commentPermission.state").value("BLOCKED")).andReturn());
        capture("PostFeedResult",mvc.perform(get("/v1/post").param("postType","ALL").param("pageSize","1")).andExpect(status().isOk()).andReturn());
        capture("PostEditableRepresentation",mvc.perform(get("/v1/post/{id}",id).param("view","edit")).andExpect(status().isOk()).andReturn());
        capture("PostCategoryPage",mvc.perform(get("/v1/post-categories").param("postType","MENTOR_QA").param("pageSize","1")).andExpect(status().isOk()).andReturn());
        capture("PostTopicPage",mvc.perform(get("/v1/topics")).andExpect(status().isOk()).andReturn());
        capture("PostCommentPageResult",mvc.perform(get("/v1/comment").param("targetType","POST").param("targetId",Long.toString(id))).andExpect(status().isOk()).andExpect(jsonPath("list[0].replyPermission.state").value("ALLOWED")).andReturn());
        capture("PostReplyPageResult",mvc.perform(get("/v1/comment/replies").param("targetType","POST").param("targetId",Long.toString(id)).param("parentId",Long.toString(root))).andExpect(status().isOk()).andExpect(jsonPath("list[0].replyToCommentId").value(Long.toString(root))).andReturn());
    }
    @Test void normalLegacyRepliesAndOptionalAttachmentFieldsConform() throws Exception {
        long id=post(false,List.of()),root=visibleAnswer(id);var c=comment(id,root,null);c.setReplyToUid(77L);long reply=comments.createComment(c);jdbc.update("UPDATE comment SET status=1 WHERE id=?",reply);
        capture("PostReplyPageResult",mvc.perform(get("/v1/comment/replies").param("targetType","POST").param("targetId",Long.toString(id)).param("parentId",Long.toString(root))).andExpect(status().isOk()).andExpect(jsonPath("list[0].replyToCommentId").doesNotExist()).andReturn());
        var attachment=cn.jualn.miniapp.module.media.model.attachment.AttachmentMetadata.builder().type(MediaType.IMAGE).url("https://cdn.example/legacy").build();
        when(context.getBean(TestMediaService.class).listAttachments(TargetType.POST,id)).thenReturn(List.of(attachment));
        var old=edits.get(id);attachment.setVerified(true);assertNotEquals(old.etag(),edits.get(id).etag());
        capture("PostEditableRepresentation",mvc.perform(get("/v1/post/{id}",id).param("view","edit")).andExpect(status().isOk()).andExpect(jsonPath("attachmentItems[0].objectKey").doesNotExist()).andReturn());
    }
    @Test void likedDefaultNormalCanReturnSparsePageButAdvancesLikeCursor() {
        long id=post(true,List.of());when(context.getBean(InteractionLikeQueries.class).pageUserLikes(any())).thenReturn(List.of(cn.jualn.miniapp.module.interact.service.like.LikeHistoryEntry.builder().id(500L).targetId(id).build()));
        var normal=postQueries.pageUserLikedPosts(42L,null,1);assertTrue(normal.getList().isEmpty());assertTrue(normal.getHasMore());assertEquals(500L,normal.getNextCursor());
        assertEquals(id,postQueries.pageUserLikedPosts(42L,null,1,"ALL").getList().get(0).getId());
        assertEquals(id,postQueries.pageUserLikedPosts(42L,null,1,"MENTOR_QA").getList().get(0).getId());
    }
    @Test void adminDictionaryHttpCreatesReadsPatchesAndNeverDeletes() throws Exception {
        var previous=cn.dev33.satoken.SaManager.getStpInterface();var storage=mock(cn.dev33.satoken.context.model.SaStorage.class);Map<String,Object> values=new HashMap<>();
        when(storage.get(org.mockito.ArgumentMatchers.anyString())).thenAnswer(i->values.get(i.getArgument(0)));
        when(storage.set(org.mockito.ArgumentMatchers.anyString(),any())).thenAnswer(i->{values.put(i.getArgument(0),i.getArgument(1));return storage;});
        when(storage.delete(org.mockito.ArgumentMatchers.anyString())).thenAnswer(i->{values.remove(i.getArgument(0));return storage;});
        cn.dev33.satoken.SaManager.getSaTokenContext().setContext(mock(cn.dev33.satoken.context.model.SaRequest.class),mock(cn.dev33.satoken.context.model.SaResponse.class),storage);
        cn.dev33.satoken.SaManager.setStpInterface(new cn.dev33.satoken.stp.StpInterface() {
            public List<String> getPermissionList(Object id,String type) {return List.of("post-dictionary:read","post-dictionary:manage");}
            public List<String> getRoleList(Object id,String type) {return List.of("admin");}
        });
        try {
            cn.jualn.miniapp.common.security.AdminStpUtil.STP_LOGIC.switchTo(9L);
            var created=mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/v1/admin/topics").contentType("application/json").content("{\"name\":\"topic\"}")).andExpect(status().isCreated()).andReturn();capture("PostTopic",created);
            String location=created.getResponse().getHeader("Location"),tag=created.getResponse().getHeader("ETag");assertNotNull(location);assertNotNull(tag);
            capture("PostTopic",mvc.perform(get(location)).andExpect(status().isOk()).andExpect(header().string("ETag",tag)).andReturn());
            mvc.perform(patch(location).contentType("application/json").content("{\"name\":\"renamed\"}")).andExpect(status().isPreconditionRequired());
            capture("PostTopic",mvc.perform(patch(location).header("If-Match",tag).contentType("application/json").content("{\"name\":\"renamed\",\"status\":\"INACTIVE\"}")).andExpect(status().isOk()).andReturn());
            mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(location)).andExpect(status().isMethodNotAllowed());
            capture("PostCategory",mvc.perform(get("/v1/admin/post-categories/{id}",category())).andExpect(status().isOk()).andReturn());
            capture("PostTopicPage",mvc.perform(get("/v1/admin/topics")).andExpect(status().isOk()).andReturn());
            capture("PostCategoryPage",mvc.perform(get("/v1/admin/post-categories")).andExpect(status().isOk()).andReturn());
            var categoryCreated=mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/v1/admin/post-categories").contentType("application/json").content("{\"name\":\"qa category\",\"postTypes\":[\"MENTOR_QA\"]}")).andExpect(status().isCreated()).andReturn();capture("PostCategory",categoryCreated);
            var categoryJson=context.getBean(ObjectMapper.class).readTree(categoryCreated.getResponse().getContentAsString());long categoryId=categoryJson.get("id").asLong();
            long qa=posts.createPost(CreatePostCommand.builder().content("question").postType(PostType.MENTOR_QA).categoryId(categoryId).build()).getId();jdbc.update("UPDATE post SET audit_status=1 WHERE id=?",qa);
            var categoryDisabled=mvc.perform(patch(categoryCreated.getResponse().getHeader("Location")).header("If-Match",categoryCreated.getResponse().getHeader("ETag")).contentType("application/json").content("{\"status\":\"INACTIVE\"}")).andExpect(status().isOk()).andReturn();capture("PostCategory",categoryDisabled);
            assertEquals("INACTIVE",postQueries.getPostDetail(qa).getCategory().status());var edited=edits.edit(qa,change("question edited"),edits.get(qa).etag());
            assertEquals(categoryId,edited.value().categoryId());
            assertEquals("/problems/post-category-invalid",assertThrows(ContractProblemException.class,()->edits.edit(qa,new cn.jualn.miniapp.module.post.service.author.EditPostCommand(null,null,categoryId,null,null,Set.of("categoryId")),edited.etag())).getType());
        } finally {cn.dev33.satoken.SaManager.setStpInterface(previous);cn.dev33.satoken.SaManager.getSaTokenContext().clearContext();}
    }
    @Configuration @EnableTransactionManagement
    @Import({cn.jualn.miniapp.config.TimeConfig.class,CommunitySubmissions.class,SavedPosts.class,cn.jualn.miniapp.module.post.service.personal.PersonalPostDetails.class,cn.jualn.miniapp.module.post.service.community.PostCommunityService.class,cn.jualn.miniapp.module.comment.service.community.CommunityCommentService.class,cn.jualn.miniapp.module.comment.service.community.CommunityVisibility.class,cn.jualn.miniapp.module.comment.service.community.CommentThreads.class,cn.jualn.miniapp.module.post.service.notification.PostCommunityNotifications.class,cn.jualn.miniapp.module.audit.service.safety.CommunitySafetyStates.class,cn.jualn.miniapp.module.post.service.query.PostQueries.class,cn.jualn.miniapp.module.post.service.governance.PostGovernanceService.class,
            cn.jualn.miniapp.module.comment.service.query.CommentQueries.class,cn.jualn.miniapp.module.comment.service.governance.CommentGovernanceService.class,
            cn.jualn.miniapp.module.comment.service.statistics.CommentCounters.class,cn.jualn.miniapp.module.post.service.interaction.PostInteractionSubject.class,
            cn.jualn.miniapp.module.audit.service.history.AutomaticAuditHistory.class,cn.jualn.miniapp.module.admin.operation.AdminAuditTestConfiguration.class,cn.jualn.miniapp.module.post.service.access.PostPublicAccess.class,PostServiceImpl.class,PostEditingService.class,PostOrganizationService.class,PostRepresentationTags.class,PostCursorCodec.class,PostCommentPermissions.class,PostQaCommentPolicy.class,PostAuditCallback.class,CommentServiceImpl.class,cn.jualn.miniapp.module.comment.service.publication.CommentAuditCallback.class,cn.jualn.miniapp.module.admin.operation.service.AdminOperationLogService.class})
    @cn.jualn.miniapp.module.post.OrdinaryGrowthTestConfiguration.Fixture
    static class Config {
        @Bean cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization authorization() {return mock(cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization.class);}
        @Bean DataSource source() {return new DriverManagerDataSource(url+"?sslMode=DISABLED&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai","root","");}
        @Bean DataSourceTransactionManager transactions(DataSource source) {return new DataSourceTransactionManager(source);}
        @Bean ObjectMapper json() {return new cn.jualn.miniapp.config.JacksonConfig().objectMapper(new org.springframework.http.converter.json.Jackson2ObjectMapperBuilder()).addMixIn(org.springframework.http.ProblemDetail.class,org.springframework.http.converter.json.ProblemDetailJacksonMixin.class);}
        @Bean SqlSessionFactory sessions(DataSource source) throws Exception {
            var factory=new MybatisSqlSessionFactoryBean();factory.setDataSource(source);var config=new MybatisConfiguration();config.setMapUnderscoreToCamelCase(true);factory.setConfiguration(config);
            var global=new com.baomidou.mybatisplus.core.config.GlobalConfig();global.setMetaObjectHandler(new cn.jualn.miniapp.config.MybatisPlusConfig().metaObjectHandler(java.time.Clock.systemUTC()));global.setDbConfig(new com.baomidou.mybatisplus.core.config.GlobalConfig.DbConfig());global.getDbConfig().setLogicNotDeleteValue("NULL");global.getDbConfig().setLogicDeleteValue("NOW()");factory.setGlobalConfig(global);
            factory.setMapperLocations(new ClassPathResource("mapper/MentorAnswerEvidence.xml"), new ClassPathResource("mapper/MentorQuestionMapper.xml"), new ClassPathResource("mapper/ContentSafetyReviewMapper.xml"), new ClassPathResource("mapper/PostCommunityMapper.xml"), new ClassPathResource("mapper/GrowthRecordMapper.xml"), new ClassPathResource("mapper/PostMapper.xml"),new ClassPathResource("mapper/PostOrganizationMapper.xml"),new ClassPathResource("mapper/CommentMapper.xml"),new ClassPathResource("mapper/CommunityCommentMapper.xml"));return factory.getObject();
        }
        <T> MapperFactoryBean<T> mapper(Class<T> type,SqlSessionFactory s) {var bean=new MapperFactoryBean<>(type);bean.setSqlSessionFactory(s);return bean;}
        @Bean MapperFactoryBean<cn.jualn.miniapp.module.post.mapper.PostCommunityMapper> community(org.apache.ibatis.session.SqlSessionFactory s){return mapper(cn.jualn.miniapp.module.post.mapper.PostCommunityMapper.class,s);}
        @Bean MapperFactoryBean<cn.jualn.miniapp.module.comment.mapper.CommunityCommentMapper> communityComments(org.apache.ibatis.session.SqlSessionFactory s){return mapper(cn.jualn.miniapp.module.comment.mapper.CommunityCommentMapper.class,s);}
        @Bean MapperFactoryBean<cn.jualn.miniapp.module.audit.mapper.ContentSafetyReviewMapper> safetyStates(org.apache.ibatis.session.SqlSessionFactory s){return mapper(cn.jualn.miniapp.module.audit.mapper.ContentSafetyReviewMapper.class,s);}
        @Bean cn.jualn.miniapp.module.user.service.account.UserAccountService accounts(){var a=mock(cn.jualn.miniapp.module.user.service.account.UserAccountService.class);when(a.canWriteCommunityContent(anyLong())).thenReturn(true);return a;}
        @Bean cn.jualn.miniapp.module.audit.service.safety.ContentSafetyInvalidation invalidation(){return mock(cn.jualn.miniapp.module.audit.service.safety.ContentSafetyInvalidation.class);}
        @Bean MapperFactoryBean<PostMapper> posts(SqlSessionFactory s) {return mapper(PostMapper.class,s);}
        @Bean MapperFactoryBean<PostOrganizationMapper> organization(SqlSessionFactory s) {return mapper(PostOrganizationMapper.class,s);}
        @Bean MapperFactoryBean<CommentMapper> comments(SqlSessionFactory s) {return mapper(CommentMapper.class,s);}
        @Bean MapperFactoryBean<ContentAuditLogMapper> logs(SqlSessionFactory s) {return mapper(ContentAuditLogMapper.class,s);}
        @Bean MapperFactoryBean<cn.jualn.miniapp.module.admin.operation.mapper.AdminOperationLogMapper> adminLogs(SqlSessionFactory s) {return mapper(cn.jualn.miniapp.module.admin.operation.mapper.AdminOperationLogMapper.class,s);}
        @Bean PostProjectionMapper postProjectionMapper() { return org.mapstruct.factory.Mappers.getMapper(PostProjectionMapper.class); }
        @Bean PostConverter postConverter() {return Mappers.getMapper(PostConverter.class);}
        @Bean cn.jualn.miniapp.common.mapper.EnumConverter enums() {return new cn.jualn.miniapp.common.mapper.EnumConverter();}
        @Bean cn.jualn.miniapp.module.comment.service.query.CommentReadProjection commentReadProjection() {return Mappers.getMapper(cn.jualn.miniapp.module.comment.service.query.CommentReadProjection.class);}
        @Bean CommentConverter commentConverter() {return Mappers.getMapper(CommentConverter.class);}
        @Bean PostDictionaryAuthorization dictionaryAuth() {return mock(PostDictionaryAuthorization.class);}
        @Bean cn.jualn.miniapp.module.activity.mapper.ActivityMapper activityMapper() {return mock(cn.jualn.miniapp.module.activity.mapper.ActivityMapper.class);}
        @Bean cn.jualn.miniapp.module.publicevent.mapper.PublicEventMapper examMapper() {return mock(cn.jualn.miniapp.module.publicevent.mapper.PublicEventMapper.class);}
        @Bean cn.jualn.miniapp.module.notify.api.NotifyService notifier() {return mock(cn.jualn.miniapp.module.notify.api.NotifyService.class);}
        @Bean MentorQualification qualification() {return mock(MentorQualification.class);}
        @Bean PostSafetyChecks safety() {return mock(PostSafetyChecks.class);}
        @Bean cn.jualn.miniapp.module.interact.service.subject.InteractionSubjects subjects(cn.jualn.miniapp.module.post.service.interaction.PostInteractionSubject posts) {return new cn.jualn.miniapp.module.interact.service.subject.InteractionSubjects(List.of(posts));}
        @Bean RedisService redis() {return mock(RedisService.class);}
        @Bean SubjectExistenceService target() {return mock(SubjectExistenceService.class);}
        @Bean TestMediaService media() {var m=mock(TestMediaService.class);when(m.listAttachments(any(),any())).thenReturn(List.of());when(m.listSimpleAttachments(any(),any())).thenReturn(List.of());when(m.batchListSimpleAttachments(any(),any())).thenReturn(Map.of());return m;}
        @Bean cn.jualn.miniapp.module.interact.service.count.InteractionCounts interactionCounts() {
            var counts=mock(cn.jualn.miniapp.module.interact.service.count.InteractionCounts.class);
            var likes = new InteractionCounts.PageLikes(Map.of(), Map.of());
            when(counts.pageLikes(any(),any())).thenReturn(likes);
            when(counts.personalPostLikes(any())).thenReturn(likes);
            when(counts.contentPage(any(),any())).thenReturn(new InteractionCounts.ContentPage(likes, Map.of()));
            return counts;
        }
        @Bean InteractionLikeQueries interactions() {return mock(InteractionLikeQueries.class);}
        @Bean PublicProfiles users() {var u=mock(PublicProfiles.class);when(u.getSimpleInfo(anyLong())).thenAnswer(i->UserBrief.builder().id(i.getArgument(0)).build());when(u.requireBriefs(any())).thenAnswer(i -> u.batchGetSimple(i.getArgument(0)));when(u.batchGetSimple(any())).thenAnswer(i->{Map<Long,UserBrief> map=new HashMap<>();for(Long id:(Collection<Long>)i.getArgument(0)){ map.put(id,UserBrief.builder().id(id).build()); }return map;});return u;}
        @Bean AuditReservationService reservations() {var r=mock(AuditReservationService.class);when(r.reserveAuditLogs(any())).thenReturn(AuditReservationResult.builder().textAuditLogId(99L).build());return r;}
        @Bean cn.jualn.miniapp.module.activity.service.interaction.ActivityInteractionSubject activity() {return mock(cn.jualn.miniapp.module.activity.service.interaction.ActivityInteractionSubject.class);}
        @Bean cn.jualn.miniapp.module.publicevent.service.interaction.PublicEventInteractionSubject exam() {return mock(cn.jualn.miniapp.module.publicevent.service.interaction.PublicEventInteractionSubject.class);}
        @Bean cn.jualn.miniapp.module.comment.service.access.CommentTargetAccess targetAccess(CommentMapper comments,cn.jualn.miniapp.module.article.service.interaction.ArticleInteractions articles,cn.jualn.miniapp.module.post.service.access.PostPublicAccess posts,cn.jualn.miniapp.module.comment.mapper.CommunityCommentMapper community) {
            return new cn.jualn.miniapp.module.comment.service.access.CommentTargetAccess(comments, articles, posts, mock(cn.jualn.miniapp.module.activity.service.query.ActivityPublicAccess.class), mock(cn.jualn.miniapp.module.publicevent.service.query.PublicEventPublicAccess.class), community);
        }
        @Bean ArticleComments canonical() {return mock(ArticleComments.class);}
        @Bean cn.jualn.miniapp.module.article.service.interaction.ArticleInteractions article() {return mock(cn.jualn.miniapp.module.article.service.interaction.ArticleInteractions.class);}
    }
}
