package cn.jualn.miniapp.module.post;

import cn.jualn.miniapp.module.user.service.account.UserAccountService;
import cn.jualn.miniapp.module.user.service.profile.PublicProfiles;


import cn.jualn.miniapp.module.audit.mapper.ContentSafetyReviewMapper;

import cn.jualn.miniapp.module.audit.mapper.ContentAuditLogMapper;

import cn.jualn.miniapp.module.audit.api.AuditReservationService;
import cn.jualn.miniapp.module.audit.service.history.AutomaticAuditHistory;
import cn.jualn.miniapp.module.audit.service.safety.CommunitySafetyStates;
import cn.jualn.miniapp.module.audit.service.safety.ContentSafetyInvalidation;
import cn.jualn.miniapp.module.comment.service.access.CommentMediaContentPolicy;
import cn.jualn.miniapp.module.comment.service.access.CommentTargetAccess;
import cn.jualn.miniapp.module.comment.service.article.ArticleCommentNotifications;
import cn.jualn.miniapp.module.comment.service.article.ArticleComments;
import cn.jualn.miniapp.module.comment.service.author.CommentService;
import cn.jualn.miniapp.module.comment.service.community.CommentThread;
import cn.jualn.miniapp.module.comment.service.community.CommentThreads;
import cn.jualn.miniapp.module.comment.service.author.CommentServiceImpl;
import cn.jualn.miniapp.module.comment.service.community.CommunityCommentService;
import cn.jualn.miniapp.module.comment.service.governance.CommentGovernanceService;
import cn.jualn.miniapp.module.comment.service.mentor.MentorAnswers;
import cn.jualn.miniapp.module.comment.service.mentor.PostQaCommentPolicy;
import cn.jualn.miniapp.module.comment.service.publication.CommentAuditCallback;
import cn.jualn.miniapp.module.comment.service.query.CommentQueries;
import cn.jualn.miniapp.module.comment.service.statistics.CommentCounters;

import cn.jualn.miniapp.common.context.UserContext;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.comment.service.author.CreateCommentCommand;
import cn.jualn.miniapp.module.comment.mapper.*;
import cn.jualn.miniapp.module.interact.mapper.*;
import cn.jualn.miniapp.module.interact.service.count.InteractionCounts;
import cn.jualn.miniapp.module.interact.service.like.InteractionLikeQueries;
import cn.jualn.miniapp.module.interact.service.like.InteractionLikes;
import cn.jualn.miniapp.module.interact.service.share.InteractionShares;
import cn.jualn.miniapp.module.interact.service.view.InteractionViews;
import cn.jualn.miniapp.module.interact.service.subject.InteractionSubjects;
import cn.jualn.miniapp.module.interact.service.access.InteractionAccess;
import cn.jualn.miniapp.module.media.TestMediaService;
import cn.jualn.miniapp.module.post.api.MentorQualification;
import cn.jualn.miniapp.module.post.api.PostSafetyChecks;
import cn.jualn.miniapp.module.post.mapper.PostCommunityMapper;
import cn.jualn.miniapp.module.post.mapper.PostMapper;
import cn.jualn.miniapp.module.post.mapper.PostOrganizationMapper;
import cn.jualn.miniapp.module.post.model.PostType;
import cn.jualn.miniapp.module.post.service.PostCursorCodec;
import cn.jualn.miniapp.module.post.service.PostRepresentationTags;
import cn.jualn.miniapp.module.post.service.access.PostMediaContentPolicy;
import cn.jualn.miniapp.module.post.service.access.PostPublicAccess;
import cn.jualn.miniapp.module.post.service.author.CreatePostCommand;
import cn.jualn.miniapp.module.post.service.author.EditPostCommand;
import cn.jualn.miniapp.module.post.service.author.PostCategoryMaintenance;
import cn.jualn.miniapp.module.post.service.author.PostEditingService;
import cn.jualn.miniapp.module.post.service.author.PostService;
import cn.jualn.miniapp.module.post.service.author.PostServiceImpl;
import cn.jualn.miniapp.module.post.service.community.CommunitySubmissions;
import cn.jualn.miniapp.module.post.service.community.PostCommunityService;
import cn.jualn.miniapp.module.post.service.dictionary.PostDictionaryAuthorization;
import cn.jualn.miniapp.module.post.service.dictionary.PostOrganizationService;
import cn.jualn.miniapp.module.post.service.governance.PostGovernanceService;
import cn.jualn.miniapp.module.post.service.governance.PostModerationCommand;
import cn.jualn.miniapp.module.post.service.interaction.PostInteractionSubject;
import cn.jualn.miniapp.module.post.service.mentor.MentorQuestions;
import cn.jualn.miniapp.module.post.service.mentor.PostCommentPermissions;
import cn.jualn.miniapp.module.post.service.notification.PostCommunityNotifications;
import cn.jualn.miniapp.module.post.service.personal.SavedPosts;
import cn.jualn.miniapp.module.post.service.query.PostFeedQuery;
import cn.jualn.miniapp.module.post.service.query.PostProjectionMapper;
import cn.jualn.miniapp.module.post.service.query.PostQueries;
import cn.jualn.miniapp.module.notify.api.NotifyService;
import cn.jualn.miniapp.module.notify.model.NotifyType;
import cn.jualn.miniapp.module.notify.payload.NotifyPayload;
import cn.jualn.miniapp.module.content.model.AdminContentType;
import cn.jualn.miniapp.module.content.service.governance.ContentModeration;
import cn.jualn.miniapp.module.content.service.query.AdminContentDetail;
import cn.jualn.miniapp.module.content.service.query.AdminContentDetails;
import cn.jualn.miniapp.module.report.api.ReportTargetAuthorization;
import cn.jualn.miniapp.module.report.model.ReportReason;
import cn.jualn.miniapp.module.report.model.ReportStatus;
import cn.jualn.miniapp.module.report.service.casework.ReportCaseDecisions;
import cn.jualn.miniapp.module.report.service.casework.ReportResolutionFacts;
import cn.jualn.miniapp.module.report.service.casework.ResolveReportCommand;
import cn.jualn.miniapp.module.report.service.personal.CreateReportCommand;
import cn.jualn.miniapp.module.report.service.personal.PersonalReports;
import cn.jualn.miniapp.module.search.mapper.SearchDocMapper;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import java.util.*;
import java.util.concurrent.*;
import javax.sql.DataSource;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mybatis.spring.mapper.MapperFactoryBean;
import org.springframework.context.annotation.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Real MySQL, Mapper, Spring transactions and MVC. Identity and external providers are explicit doubles. */
@EnabledIfSystemProperty(named="community.test.jdbcUrl",matches="jdbc:mysql://127[.]0[.]0[.]1:13381/post_community_test")
class PostCommunityDatabaseTest {
    static AnnotationConfigApplicationContext context;
    static JdbcTemplate db;
    static final java.util.List<java.util.Map<String,Object>> captures=new java.util.ArrayList<>();
    PostCommunityService community;
    @BeforeAll static void start() {
        var source=new DriverManagerDataSource(System.getProperty("community.test.jdbcUrl")+"?allowPublicKeyRetrieval=true&sslMode=DISABLED&serverTimezone=Asia/Shanghai","root","");
        var sessionProperties=new java.util.Properties();sessionProperties.setProperty("sessionVariables","time_zone='+08:00'");source.setConnectionProperties(sessionProperties);
        db=new JdbcTemplate(source);
        assertEquals("+08:00",db.queryForObject("SELECT @@session.time_zone",String.class));
        assertEquals(System.getProperty("community.test.serverUuid"),db.queryForObject("SELECT @@server_uuid",String.class));
        org.flywaydb.core.Flyway.configure().dataSource(source).load().migrate();
        context=new AnnotationConfigApplicationContext(Config.class);
        for(String table:List.of("post_creation_receipt","post_favorite","post_view_history","post_view_day","post_share_event"))db.update("DELETE FROM "+table+" WHERE actor_id IN(99101,99102)");
        db.update("DELETE FROM report_resolution WHERE handler_id=99102");db.update("DELETE FROM report WHERE reporter_id IN(99101,99102)");
        db.update("DELETE FROM comment_management_history WHERE comment_id IN(SELECT id FROM comment WHERE user_id IN(99101,99102))");
        db.update("DELETE FROM like_record WHERE user_id IN(99101,99102)");db.update("DELETE FROM share_record WHERE user_id IN(99101,99102)");
        db.update("DELETE FROM comment WHERE user_id IN(99101,99102)");
        db.update("DELETE FROM post_management_history WHERE post_id IN(SELECT id FROM post WHERE user_id=99101)");
        db.update("DELETE FROM post WHERE user_id=99101");
        db.update("INSERT IGNORE INTO user_profile(id,openid,nickname) VALUES(99101,'community-actor','actor'),(99102,'community-other','other')");
    }
    @AfterAll static void close() throws Exception {
        if (context == null) return;
        try {
            var directory = java.nio.file.Files.createDirectories(java.nio.file.Path.of("target/post-community"));
            java.nio.file.Files.writeString(directory.resolve("responses.json"),
                    context.getBean(com.fasterxml.jackson.databind.ObjectMapper.class).writeValueAsString(captures));
        } finally {
            context.close();
        }
    }
    @BeforeEach void actor() {UserContext.setUserId(99101L);community=context.getBean(PostCommunityService.class);}
    @AfterEach void clear() {UserContext.clear();}
    CreatePostCommand command(String text) {return CreatePostCommand.builder().postType(PostType.NORMAL).content(text).build();}
    long create(String text) {return community.create(command(text),null).id();}
    CreateCommentCommand comment(long post,Long parent,Long reply,String text) {var c=new CreateCommentCommand();c.setTargetType(TargetType.POST);c.setTargetId(post);c.setParentId(parent);c.setReplyToCommentId(reply);c.setContent(text);return c;}
    void passed(long id) {db.update("UPDATE post SET audit_status=1 WHERE id=?",id);}

    @Test void preflightFailureIsZeroAcceptanceAndReceiptIsAtomic() {
        var safety=context.getBean(PostSafetyChecks.class);doThrow(new IllegalStateException("provider unavailable")).when(safety).check(anyLong(),anyLong(),eq("\nblocked"),any());
        long before=db.queryForObject("SELECT COUNT(*) FROM post",Long.class);
        assertThrows(IllegalStateException.class,()->community.create(command("blocked"),"blocked-key"));
        assertEquals(before,db.queryForObject("SELECT COUNT(*) FROM post",Long.class));
        assertNull(context.getBean(PostCommunityMapper.class).receipt(99101,"POST","blocked-key"));reset(safety);
        var first=community.create(command("accepted"),"intent-1");assertEquals(first.id(),community.create(command("accepted"),"intent-1").id());
        assertEquals(first.id(),community.receipt("intent-1").id());
        assertEquals("/problems/idempotency-key-reused",assertThrows(ContractProblemException.class,()->community.create(command("different"),"intent-1")).getType());
        UserContext.setUserId(99102L);assertThrows(RuntimeException.class,()->community.receipt("intent-1"));assertThrows(RuntimeException.class,()->community.mine(first.id()));
    }
    @Test void temporaryDeadlineIsExclusiveAndPrivateEditsKeepStrongConcurrency() {
        long id=create("temporary");var access=context.getBean(PostPublicAccess.class);access.require(id,false);
        var post=context.getBean(PostMapper.class).selectById(id);assertTrue(!post.getTemporaryVisibleUntil().isAfter(post.getAcceptedAt().plusMinutes(10)));
        assertFalse(PostPublicAccess.visible(post,post.getTemporaryVisibleUntil()));
        db.update("UPDATE post SET temporary_visible_until=DATE_SUB(NOW(6),INTERVAL 1 SECOND) WHERE id=?",id);
        assertThrows(RuntimeException.class,()->access.require(id,false));assertEquals("PRIVATE",community.mine(id).submission().lifecycle().visibility());
        var edits=context.getBean(PostEditingService.class);var old=edits.get(id);var saved=edits.edit(id,new EditPostCommand(null,"corrected",null,null,null,Set.of("content")),old.etag());
        assertEquals("corrected",saved.value().content());assertNotEquals(old.etag(),saved.etag());
        assertThrows(ContractProblemException.class,()->edits.edit(id,new EditPostCommand(null,"stale",null,null,null,Set.of("content")),old.etag()));
    }
    @Test void simultaneousSameIntentCommitsOnePost() throws Exception {
        var pool=Executors.newFixedThreadPool(2);var start=new CountDownLatch(1);
        try {
            Callable<Long> call=()->{UserContext.setUserId(99101L);try{start.await();return community.create(command("concurrent"),"race-key").id();}finally{UserContext.clear();}};
            var a=pool.submit(call);var b=pool.submit(call);start.countDown();assertEquals(a.get(20,TimeUnit.SECONDS),b.get(20,TimeUnit.SECONDS));
            assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM post WHERE content='concurrent'",Integer.class));
        } finally {pool.shutdownNow();}
    }
    @Test void dailyViewsHistoryClearExpiryAndUnavailableFavoritesAreIndependent() {
        long id=create("viewed");passed(id);var views=context.getBean(InteractionViews.class);views.view(TargetType.POST,id);views.view(TargetType.POST,id);
        assertEquals(1,db.queryForObject("SELECT view_count FROM post WHERE id=?",Integer.class,id));
        assertEquals(1,context.getBean(SavedPosts.class).saved(true,null,50).items().stream().filter(x->x.postId()==id).count());
        context.getBean(SavedPosts.class).clearHistory();views.view(TargetType.POST,id);assertEquals(1,db.queryForObject("SELECT view_count FROM post WHERE id=?",Integer.class,id));
        context.getBean(SavedPosts.class).favorite(id,true);context.getBean(SavedPosts.class).favorite(id,true);assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM post_favorite WHERE post_id=?",Integer.class,id));
        db.update("UPDATE post_view_history SET last_viewed_at=DATE_SUB(NOW(6),INTERVAL 90 DAY) WHERE post_id=?",id);
        assertTrue(context.getBean(SavedPosts.class).saved(true,null,50).items().stream().noneMatch(x->x.postId()==id));
        db.update("UPDATE post SET admin_hidden=TRUE WHERE id=?",id);
        var relation=context.getBean(SavedPosts.class).saved(false,null,50).items().stream().filter(x->x.postId()==id).findFirst().orElseThrow();assertEquals("UNAVAILABLE",relation.availability());assertNull(relation.post());context.getBean(SavedPosts.class).favorite(id,false);
    }
    @Test void threadPlaceholderRetainsNewReplyWithoutIdentityAndDoesNotExposeLegacyReply() {
        long post=create("discussion");passed(post);var writer=context.getBean(CommentService.class);var callback=context.getBean(CommentAuditCallback.class);
        long root=writer.createComment(comment(post,null,null,"root secret"));
        new TransactionTemplate(context.getBean(DataSourceTransactionManager.class)).execute(tx->{callback.activateCommentAfterAuditPass(root);return null;});
        long reply=writer.createComment(comment(post,root,root,"visible reply"));
        new TransactionTemplate(context.getBean(DataSourceTransactionManager.class)).execute(tx->{callback.activateCommentAfterAuditPass(reply);return null;});
        db.update("INSERT INTO comment(target_type,target_id,user_id,parent_id,content,status,audit_status,community_thread) VALUES(1,?,99102,?,'old hidden reply',1,1,FALSE)",post,root);
        writer.removeComment(root);
        var personal = context.getBean(CommunityCommentService.class);
        var own = personal.mine(null, 1).items().get(0);
        assertEquals(reply, own.submission().id());
        assertEquals("PUBLIC", own.submission().visibility());
        assertEquals("visible reply", own.content());
        UserContext.setUserId(99102L);
        assertEquals("PRIVATE", personal.mine(null, 1).items().get(0).submission().visibility());
        UserContext.setUserId(99101L);
        var threads=context.getBean(cn.jualn.miniapp.module.comment.service.community.CommentThreads.class);var node=(cn.jualn.miniapp.module.comment.service.community.CommentThread.PlaceholderRoot)threads.roots(post,null,20).getList().get(0);
        assertEquals("AUTHOR_DELETED",node.state());var serialized=context.getBean(com.fasterxml.jackson.databind.ObjectMapper.class).valueToTree(node);assertFalse(serialized.has("author"));assertFalse(serialized.has("content"));assertEquals(1,node.replyCount());
        assertEquals(1,threads.replies(post,root,null,20,null).getList().size());assertEquals("AVAILABLE",threads.context(post,reply).availability());assertEquals("UNAVAILABLE",threads.context(post,root).availability());
        var item=threads.replies(post,root,null,20,null).getList().get(0);assertNull(item.replyToUser());
        assertThrows(RuntimeException.class,()->context.getBean(CommentTargetAccess.class).requireReplyRoot(root,TargetType.POST,post));
    }
    @Test void threadPageLimitsRootsBeforePreviewAndCountsAllVisibleRepliesForEachRoot() {
        long post = create("thread page");
        passed(post);
        var writer = context.getBean(CommentService.class);
        var threads = context.getBean(CommentThreads.class);
        long older = writer.createComment(comment(post, null, null, "older root"));
        publish(older);
        long newer = writer.createComment(comment(post, null, null, "newer root"));
        publish(newer);
        long first = writer.createComment(comment(post, newer, newer, "first"));
        publish(first);
        long second = writer.createComment(comment(post, newer, first, "second"));
        publish(second);
        long third = writer.createComment(comment(post, newer, newer, "third"));
        publish(third);
        writer.createComment(comment(post, newer, newer, "pending"));
        var page = threads.roots(post, null, 1);
        assertTrue(page.getHasMore());
        assertEquals(newer, page.getNextCursor());
        var top = (CommentThread.VisibleRoot) page.getList().get(0);
        assertEquals(3, top.replyCount());
        assertEquals(List.of(third, second), top.previewReplies().stream().map(CommentThread.Reply::id).toList());
        assertNotNull(top.previewReplies().get(1).replyToUser());
        var tail = threads.roots(post, page.getNextCursor(), 1);
        assertFalse(tail.getHasMore());
        var empty = (CommentThread.VisibleRoot) tail.getList().get(0);
        assertEquals(older, empty.id());
        assertEquals(0, empty.replyCount());
        assertTrue(empty.previewReplies().isEmpty());
        // A malformed historical cross-thread pointer must not disclose an unrelated author's identity.
        db.update("UPDATE comment SET reply_to_comment_id=? WHERE id=?", older, second);
        var replies = threads.replies(post, newer, null, 2, null);
        assertEquals(List.of(third, second), replies.getList().stream().map(CommentThread.Reply::id).toList());
        assertEquals(second, replies.getNextCursor());
        assertNull(replies.getList().get(1).replyToUser());
    }

    @Test void managementCommentContextCannotDiscloseHiddenPostsOrForeignReplyTargets() {
        long post=create("readable content"); passed(post);
        var writer=context.getBean(CommentService.class);
        long root=writer.createComment(comment(post,null,null,"readable root")); publish(root);
        long reply=writer.createComment(comment(post,root,root,"readable reply")); publish(reply);
        long other=writer.createComment(comment(post,null,null,"foreign thread")); publish(other);
        var mapper=context.getBean(cn.jualn.miniapp.module.content.mapper.AdminContentMapper.class);
        var available=mapper.selectCommentContexts(List.of(reply),true).get(0);
        assertEquals(post,available.getTargetId());
        assertEquals(root,available.getParentCommentId());
        assertEquals("readable root",available.getParentContentPreview());
        var unauthorized=mapper.selectCommentContexts(List.of(reply),false).get(0);
        assertNull(unauthorized.getTargetId()); assertNull(unauthorized.getParentCommentId());
        db.update("UPDATE comment SET reply_to_comment_id=? WHERE id=?",other,reply);
        var invalidReply=mapper.selectCommentContexts(List.of(reply),true).get(0);
        assertEquals(post,invalidReply.getTargetId()); assertNull(invalidReply.getParentCommentId());
        db.update("UPDATE comment SET reply_to_comment_id=? WHERE id=?",root,reply);
        db.update("UPDATE comment SET status=3,deleted_at=NOW(6) WHERE id=?",root);
        assertNull(mapper.selectCommentContexts(List.of(reply),true).get(0).getParentCommentId());
        db.update("UPDATE post SET admin_hidden=TRUE WHERE id=?",post);
        var hidden=mapper.selectCommentContexts(List.of(reply),true).get(0);
        assertNull(hidden.getTargetId()); assertNull(hidden.getTargetTitle()); assertNull(hidden.getParentCommentId());
    }

    @Test void provenHideRestoreAndAuthorDeletionAreIndependent() {
        long id=create("managed");passed(id);var governance=context.getBean(PostGovernanceService.class);
        var action=PostModerationCommand.builder().operatorId(99102L).postId(id).reason("management correction").build();
        governance.takeDownPost(action);assertEquals("PRIVATE",community.mine(id).submission().lifecycle().visibility());
        assertThrows(ContractProblemException.class,()->governance.pinPost(action));
        assertThrows(ContractProblemException.class,()->governance.featurePost(action));
        assertFalse(db.queryForObject("SELECT is_pinned OR is_featured FROM post WHERE id=?",Boolean.class,id));
        assertThrows(ContractProblemException.class,()->context.getBean(PostEditingService.class).get(id));
        db.update("UPDATE post SET audit_status=2 WHERE id=?",id);assertThrows(ContractProblemException.class,()->governance.restorePost(action));
        db.update("UPDATE post SET audit_status=1 WHERE id=?",id);governance.restorePost(action);context.getBean(PostPublicAccess.class).require(id,false);
        governance.takeDownPost(action);context.getBean(PostService.class).removePost(id);assertThrows(ContractProblemException.class,()->governance.restorePost(action));
        assertThrows(RuntimeException.class,()->community.mine(id));
    }
    @Test void categoryAndAuthorEditShareOneStrongVersion() {
        db.update("INSERT IGNORE INTO post_category(id,name) VALUES(99109,'synthetic')");
        db.update("INSERT IGNORE INTO post_category_type(category_id,post_type) VALUES(99109,'NORMAL')");
        long id=create("category");passed(id);var edits=context.getBean(PostEditingService.class);var before=edits.get(id);
        var storage=mock(cn.dev33.satoken.context.model.SaStorage.class);Map<String,Object> values=new HashMap<>();
        when(storage.get(anyString())).thenAnswer(i->values.get(i.getArgument(0)));when(storage.set(anyString(),any())).thenAnswer(i->{values.put(i.getArgument(0),i.getArgument(1));return storage;});when(storage.delete(anyString())).thenAnswer(i->{values.remove(i.getArgument(0));return storage;});
        cn.dev33.satoken.SaManager.getSaTokenContext().setContext(mock(cn.dev33.satoken.context.model.SaRequest.class),mock(cn.dev33.satoken.context.model.SaResponse.class),storage);
        try {
            cn.jualn.miniapp.common.security.AdminStpUtil.STP_LOGIC.switchTo(99102L);
            var maintenance=context.getBean(PostCategoryMaintenance.class);
            var after=maintenance.set(id,99109L,before.etag());assertNotEquals(before.etag(),after.etag());
            var repeated=maintenance.set(id,99109L,after.etag());
            assertEquals(after.etag(),repeated.etag());
            assertEquals(1L,db.queryForObject("SELECT COUNT(*) FROM post_management_history WHERE post_id=? AND action='CHANGE_CATEGORY'",Long.class,id));
            assertEquals("category",db.queryForObject("SELECT content FROM post WHERE id=?",String.class,id));
            assertThrows(ContractProblemException.class,()->edits.edit(id,new EditPostCommand(null,"old draft",null,null,null,Set.of("content")),before.etag()));
        } finally {cn.dev33.satoken.SaManager.getSaTokenContext().clearContext();}
    }

    @org.apache.ibatis.plugin.Intercepts(@org.apache.ibatis.plugin.Signature(
            type = org.apache.ibatis.executor.statement.StatementHandler.class, method = "prepare",
            args = {java.sql.Connection.class, Integer.class}))
    static class PageStatements implements org.apache.ibatis.plugin.Interceptor {
        private static final ThreadLocal<List<String>> capture = new ThreadLocal<>();

        @Override
        public Object intercept(org.apache.ibatis.plugin.Invocation invocation) throws Throwable {
            var statements = capture.get();
            if (statements != null) {
                var handler = (org.apache.ibatis.executor.statement.StatementHandler) invocation.getTarget();
                statements.add(handler.getBoundSql().getSql());
            }
            return invocation.proceed();
        }

        static int count(Runnable page) {
            var sql = new java.util.ArrayList<String>();
            capture.set(sql);
            try {
                page.run();
                assertFalse(sql.isEmpty());
                assertTrue(sql.stream().noneMatch(statement -> statement.toUpperCase(java.util.Locale.ROOT).contains("FOR UPDATE")));
                return sql.size();
            } finally {
                capture.remove();
            }
        }
    }

    @Test void briefBatchPreservesInactiveAuthorsAndExcludesDeletedRows() {
        var profiles = context.getBean(cn.jualn.miniapp.module.user.mapper.UserProfileMapper.class);
        var db = new JdbcTemplate(context.getBean(DataSource.class));
        new TransactionTemplate(context.getBean(DataSourceTransactionManager.class)).executeWithoutResult(tx -> {
            tx.setRollbackOnly();
            db.update("UPDATE user_profile SET status=0 WHERE id=99102");
            var ids = List.of(99101L, 99102L);
            assertEquals(2, profiles.selectBriefBatch(ids).size());
            assertEquals(1, profiles.selectSimpleBatch(ids).size());
            db.update("UPDATE user_profile SET deleted_at=NOW() WHERE id=99102");
            assertTrue(profiles.selectBriefBatch(List.of(99102L)).isEmpty());
        });
    }

    @Test void personalPageStatementCountDoesNotGrowWithRows() {
        var saved = context.getBean(SavedPosts.class);
        for (int i = 0; i < 5; i++) {
            long id = create("batch page " + i);
            passed(id);
            saved.favorite(id, true);
        }
        int mine = PageStatements.count(() -> assertEquals(1, community.mine(null, 1).items().size()));
        int favorites = PageStatements.count(() -> assertEquals(1, saved.saved(false, null, 1).items().size()));
        assertEquals(mine, PageStatements.count(() -> assertEquals(5, community.mine(null, 5).items().size())));
        assertEquals(favorites, PageStatements.count(() -> assertEquals(5, saved.saved(false, null, 5).items().size())));
        System.out.printf("MyBatis statements for 1 and 5 posts: mine=%d favorites=%d%n", mine, favorites);
    }

    @Test void authorPrivatePaginationAndNoStoreHttp() throws Exception {
        for(int i=0;i<22;i++)create("page "+i);
        var first=community.mine(null,20);assertTrue(first.hasMore());var next=community.mine(first.nextCursor(),20);assertFalse(next.items().isEmpty());
        var ids=new HashSet<Long>();first.items().forEach(x->assertTrue(ids.add(x.post().getId())));next.items().forEach(x->assertTrue(ids.add(x.post().getId())));
        var json=context.getBean(com.fasterxml.jackson.databind.ObjectMapper.class);
        var mvc=org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup(new cn.jualn.miniapp.module.post.web.PersonalPostController(community,context.getBean(SavedPosts.class))).setMessageConverters(new org.springframework.http.converter.json.MappingJackson2HttpMessageConverter(json)).build();
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/v1/users/me/posts")).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("Cache-Control","no-store")).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[0].submission.lifecycle.visibility").exists());
    }

    @Test void reportNoneTakeDownAndNotificationFailureCommitAsOneResolution() {
        long id=create("reported");passed(id);
        var reports=context.getBean(cn.jualn.miniapp.module.report.service.personal.PersonalReports.class);
        var input=new cn.jualn.miniapp.module.report.service.personal.CreateReportCommand();input.setTargetType(TargetType.POST);input.setTargetId(id);input.setReason(cn.jualn.miniapp.module.report.model.ReportReason.OTHER);
        long report=reports.createReport(input).getId();assertEquals("/problems/report-duplicate",assertThrows(ContractProblemException.class,()->reports.createReport(input)).getType());
        var resolver=context.getBean(cn.jualn.miniapp.module.report.service.casework.ReportCaseDecisions.class);
        var decision=cn.jualn.miniapp.module.report.service.casework.ResolveReportCommand.builder().operatorId(99102L).targetType("post").targetId(id).decision(cn.jualn.miniapp.module.report.model.ReportStatus.VIOLATION_HANDLED).contentAction("NONE").remark("verified retained").build();
        resolver.resolveCase(decision);assertEquals("UPHELD_RETAINED",reports.getMyReport(report).getOutcome());assertFalse(context.getBean(PostMapper.class).selectById(id).getAdminHidden());
        UserContext.setUserId(99102L);long later=reports.createReport(input).getId();assertEquals(cn.jualn.miniapp.module.report.model.ReportStatus.PENDING,reports.getMyReport(later).getStatus());UserContext.setUserId(99101L);
        decision.setContentAction("TAKE_DOWN");
        var notifications=context.getBean(cn.jualn.miniapp.module.notify.api.NotifyService.class);
        doAnswer(i->{cn.jualn.miniapp.module.notify.payload.NotifyPayload payload=i.getArgument(0);if(payload.getType()==cn.jualn.miniapp.module.notify.model.NotifyType.POST_REPORT_RESOLVED)throw new IllegalStateException("inbox acceptance failed");return null;}).when(notifications).processNotificationPayload(any());
        try {assertThrows(IllegalStateException.class,()->resolver.resolveCase(decision));assertFalse(context.getBean(PostMapper.class).selectById(id).getAdminHidden());assertEquals(0,db.queryForObject("SELECT status FROM report WHERE id=?",Integer.class,later));}finally{reset(notifications);}
        resolver.resolveCase(decision);assertTrue(context.getBean(PostMapper.class).selectById(id).getAdminHidden());assertEquals("UPHELD_HIDDEN",db.queryForObject("SELECT outcome FROM report WHERE id=?",String.class,later));assertEquals(2,context.getBean(cn.jualn.miniapp.module.report.service.casework.ReportResolutionFacts.class).history("post",id).size());
    }
    private List<Long> pendingReports(TargetType type, long targetId) {
        var reports = context.getBean(PersonalReports.class);
        var request = new CreateReportCommand();
        request.setReason(ReportReason.OTHER);
        request.setTargetType(type);
        request.setTargetId(targetId);
        request.setRemark("举报人说明");
        UserContext.setUserId(99101L);
        Long first = reports.createReport(request).getId();
        UserContext.setUserId(99102L);
        Long second = reports.createReport(request).getId();
        UserContext.setUserId(99101L);
        return List.of(first, second);
    }

    @Test void fullDecisionRemarkIsStoredForEveryLockedReportAndTheImmutableHistoryOnly() {
        var decisions = context.getBean(ReportCaseDecisions.class);
        var facts = context.getBean(ReportResolutionFacts.class);
        for (int size : List.of(4, 255)) {
            for (ReportStatus status : List.of(ReportStatus.NORMAL_HANDLED, ReportStatus.VIOLATION_HANDLED)) {
                long post = create("case " + size + status);
                passed(post);
                List<Long> ids = pendingReports(TargetType.POST, post);
                String text = "核实" + "😀".repeat(size - 2);
                var decision = ResolveReportCommand.builder().operatorId(99102L).targetType("post").targetId(post)
                        .decision(status).contentAction(status == ReportStatus.NORMAL_HANDLED ? null : "NONE")
                        .remark("核实" + "😀".repeat(254)).build();
                assertOversizedRemarkRejected(decisions, decision);
                requireUntouchedCase(TargetType.POST, post);
                decision.setRemark(text);
                decisions.resolveCase(decision);
                assertEquals(List.of(text, text), db.queryForList(
                        "SELECT handle_remark FROM report WHERE target_type=1 AND target_id=? ORDER BY id", String.class, post));
                assertEquals(List.of(status.getCode(), status.getCode()), db.queryForList(
                        "SELECT status FROM report WHERE target_type=1 AND target_id=? ORDER BY id", Integer.class, post));
                assertEquals("举报人说明", context.getBean(PersonalReports.class).getMyReport(ids.get(0)).getRemark());
                var history = facts.history("post", post);
                assertEquals(1, history.size());
                assertEquals(ids.stream().map(String::valueOf).toList(), history.get(0).reportIds());
                assertEquals(text, history.get(0).remark());
                assertEquals("NONE", history.get(0).contentAction());
                assertEquals(status == ReportStatus.NORMAL_HANDLED ? "NOT_UPHELD" : "UPHELD_RETAINED", history.get(0).outcome());
                assertFalse(context.getBean(PostMapper.class).selectById(post).getAdminHidden());
                assertTrue(context.getBean(PostCommunityMapper.class).historyFor(post).isEmpty());
            }
        }
    }

    private static void assertOversizedRemarkRejected(ReportCaseDecisions decisions, ResolveReportCommand command) {
        var denied = assertThrows(ContractProblemException.class, () -> decisions.resolveCase(command));
        assertEquals("/problems/conflict", denied.getType());
        assertEquals("结案备注长度必须在4到255个字符之间", denied.getMessage());
    }

    private void requireUntouchedCase(TargetType type, long id) {
        assertEquals(2, db.queryForObject("""
                SELECT COUNT(*) FROM report WHERE target_type=? AND target_id=?
                  AND status=0 AND handle_remark IS NULL AND outcome IS NULL
                """, Integer.class, type.getCode(), id));
        boolean isPost = type == TargetType.POST;
        assertTrue(context.getBean(ReportResolutionFacts.class).history(isPost ? "post" : "comment", id).isEmpty());
        if (isPost) {
            assertFalse(context.getBean(PostMapper.class).selectById(id).getAdminHidden());
            assertTrue(context.getBean(PostCommunityMapper.class).historyFor(id).isEmpty());
        } else {
            assertEquals(1, db.queryForObject("SELECT status FROM comment WHERE id=?", Integer.class, id));
            assertTrue(context.getBean(CommunityCommentMapper.class).historyFor(id).isEmpty());
        }
    }

    @Test void linkedTakedownsKeepTheFullReasonOrRejectWithoutClosingAnyReport() {
        var decisions = context.getBean(ReportCaseDecisions.class);
        var permissions = context.getBean(ReportTargetAuthorization.class);
        var facts = context.getBean(ReportResolutionFacts.class);
        for (TargetType type : List.of(TargetType.POST, TargetType.COMMENT)) {
            for (boolean reportGrant : List.of(true, false)) {
                long post = create("linked " + type + reportGrant);
                passed(post);
                boolean isPost = type == TargetType.POST;
                String target = isPost ? "post" : "comment";
                long id = isPost ? post : context.getBean(CommentService.class)
                        .createComment(comment(post, null, null, "reported comment"));
                if (!isPost) publish(id);
                List<Long> ids = pendingReports(type, id);
                when(permissions.mayDispose(target, id, 99102L)).thenReturn(reportGrant);
                var command = ResolveReportCommand.builder().operatorId(99102L).targetType(target).targetId(id)
                        .decision(ReportStatus.VIOLATION_HANDLED).contentAction(reportGrant ? "TAKE_DOWN" : null).build();
                command.setRemark("中".repeat(256));
                assertOversizedRemarkRejected(decisions, command);
                requireUntouchedCase(type, id);
                String text = "核实" + "😀".repeat(253);
                command.setRemark(text);
                // Fail after the owner has changed content and inserted its history, not just on validation.
                var notifications = context.getBean(NotifyService.class);
                var failure = new IllegalStateException("content notification failed");
                doAnswer(call -> {
                    NotifyPayload payload = call.getArgument(0);
                    if (payload.getType() == NotifyType.POST_CONTENT_HANDLED) throw failure;
                    return null;
                }).when(notifications).processNotificationPayload(any());
                try {
                    assertSame(failure, assertThrows(IllegalStateException.class, () -> decisions.resolveCase(command)));
                    requireUntouchedCase(type, id);
                } finally {
                    reset(notifications);
                }
                decisions.resolveCase(command);
                var history = isPost ? context.getBean(PostCommunityMapper.class).historyFor(id)
                        : context.getBean(CommunityCommentMapper.class).historyFor(id);
                assertEquals(1, history.size());
                assertEquals("TAKE_DOWN", history.get(0).action());
                assertEquals(text, history.get(0).reason());
                var resolution = facts.history(target, id).get(0);
                assertEquals(text, resolution.remark());
                assertEquals(ids.stream().map(String::valueOf).toList(), resolution.reportIds());
                assertEquals("UPHELD_HIDDEN", resolution.outcome());
                assertEquals(List.of(text, text), db.queryForList(
                        "SELECT handle_remark FROM report WHERE target_type=? AND target_id=? ORDER BY id",
                        String.class, type.getCode(), id));
                if (isPost) assertTrue(context.getBean(PostMapper.class).selectById(id).getAdminHidden());
                else assertEquals(4, db.queryForObject("SELECT status FROM comment WHERE id=?", Integer.class, id));
                if (reportGrant) verify(permissions, atLeastOnce()).requireDisposal(target, id, 99102L);
                else verify(permissions, never()).requireDisposal(target, id, 99102L);
            }
        }
    }

    @Test void likesAndObservableSharesDeduplicateWithoutProducingOrdinaryLikeNotifications() {
        long id=create("interactions");passed(id);UserContext.setUserId(99102L);
        var notifications=context.getBean(cn.jualn.miniapp.module.notify.api.NotifyService.class);clearInvocations(notifications);
        var likes=context.getBean(InteractionLikes.class);likes.like(TargetType.POST,id);likes.like(TargetType.POST,id);assertEquals(1,context.getBean(InteractionCounts.class).getLikeCount(TargetType.POST,id));verifyNoInteractions(notifications);
        var shares=context.getBean(InteractionShares.class);shares.share(TargetType.POST,id,1,"WECHAT_SHARE_INVOKED","share-event");shares.share(TargetType.POST,id,1,"WECHAT_SHARE_INVOKED","share-event");assertEquals(1,context.getBean(InteractionCounts.class).getShareCount(TargetType.POST,id));
        assertThrows(ContractProblemException.class,()->shares.share(TargetType.POST,id,null,"POSTER_SAVED","share-event"));
        db.update("UPDATE post SET admin_hidden=TRUE WHERE id=?",id);likes.unlike(TargetType.POST,id);assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM like_record WHERE target_type=1 AND target_id=?",Integer.class,id));
    }
    @Test @EnabledIfSystemProperty(named="community.test.redisContainer",matches="codex-post-community-redis-1031")
    void dailyViewFactsAndReadsSurviveOwnedRedisOutage() throws Exception {
        long id=create("redis independent");passed(id);
        assertEquals(0,new ProcessBuilder("docker","pause",System.getProperty("community.test.redisContainer")).start().waitFor());
        try {context.getBean(InteractionViews.class).view(TargetType.POST,id);context.getBean(InteractionViews.class).view(TargetType.POST,id);assertEquals(1,context.getBean(InteractionCounts.class).getViewCount(TargetType.POST,id));}
        finally {assertEquals(0,new ProcessBuilder("docker","unpause",System.getProperty("community.test.redisContainer")).start().waitFor());}
        context.getBean(InteractionViews.class).view(TargetType.POST,id);assertEquals(1,context.getBean(InteractionCounts.class).getViewCount(TargetType.POST,id));
    }
    @Test void migratedCatalogMatchesTheArtifactAndDoesNotEnableLegacyRestore() {
        var catalog=new cn.jualn.miniapp.module.authorization.service.catalog.RbacCatalog();
        var mapper = context.getBean(cn.jualn.miniapp.module.authorization.mapper.RbacMapper.class);
        catalog.verify(mapper.permissions(), mapper.roles(), mapper.members());
        assertFalse(catalog.permissions().stream().anyMatch(entry -> "post:restore".equals(entry.code())));
        assertEquals(0, db.queryForObject(
                "SELECT COUNT(*) FROM rbac_permission_definition WHERE code='post:restore'", Integer.class));
    }
    @Test void currentAccountLockReturnsTheStableRestrictionProblem() {
        var actual=new UserAccountService(context.getBean(cn.jualn.miniapp.module.user.mapper.UserProfileMapper.class),context.getBean(cn.jualn.miniapp.infrastructure.cache.RedisService.class));
        db.update("UPDATE user_profile SET status=2,ban_expire_at=NULL WHERE id=99101");
        try {
            var error=assertThrows(ContractProblemException.class,()->new TransactionTemplate(context.getBean(DataSourceTransactionManager.class)).execute(tx->{actual.lockCommunityWriter(99101);return null;}));
            assertEquals("/problems/account-content-restricted",error.getType());assertEquals("MUTED",error.getRestriction());assertEquals("MUTED",new cn.jualn.miniapp.common.exception.GlobalExceptionHandler().handleContractProblem(error).getBody().getProperties().get("restriction"));
        } finally {db.update("UPDATE user_profile SET status=1 WHERE id=99101");}
    }
    @Test void removingRootDoesNotCancelTheSafetyRoundOfAnAcceptedCommunityReply() {
        long post=create("pending continuity");passed(post);var writer=context.getBean(CommentService.class);
        long root=writer.createComment(comment(post,null,null,"root"));db.update("UPDATE comment SET status=1,audit_status=1 WHERE id=?",root);
        long current=writer.createComment(comment(post,root,root,"pending current reply"));
        long legacy=writer.createComment(comment(post,root,root,"pending legacy scope"));db.update("UPDATE comment SET community_thread=FALSE WHERE id=?",legacy);
        long currentRound=round(current),legacyRound=round(legacy);
        writer.removeComment(root);
        new TransactionTemplate(context.getBean(DataSourceTransactionManager.class)).execute(tx->{new ContentSafetyInvalidation(context.getBean(ContentSafetyReviewMapper.class)).invalidateTarget(4,root,"target-deleted");return null;});
        assertEquals("checking",db.queryForObject("SELECT state FROM content_safety_review WHERE task_id=?",String.class,currentRound));
        assertEquals("invalidated",db.queryForObject("SELECT state FROM content_safety_review WHERE task_id=?",String.class,legacyRound));
        new TransactionTemplate(context.getBean(DataSourceTransactionManager.class)).execute(tx->{context.getBean(CommentAuditCallback.class).activateCommentAfterAuditPass(current);return null;});
        assertEquals("AVAILABLE",context.getBean(cn.jualn.miniapp.module.comment.service.community.CommentThreads.class).context(post,current).availability());
    }
    private long round(long comment) {
        var log=cn.jualn.miniapp.module.audit.entity.ContentAuditLog.builder().targetType(4).targetId(comment).auditSource(1).finalResult(0).build();context.getBean(ContentAuditLogMapper.class).insert(log);
        var r=new cn.jualn.miniapp.module.audit.entity.ContentSafetyReview();r.setTaskId(log.getId());r.setTargetType(4);r.setTargetId(comment);r.setSubmissionVersion(java.util.UUID.randomUUID().toString());r.setScene("post-comment");r.setResourceNamespace("POST");r.setBusinessRevision(0L);r.setSnapshotTitle("comment");r.setSnapshotContent("pending");r.setSnapshotAttachments("[]");r.setExpectedChecks(1);r.setState("checking");r.setCreatedAt(cn.jualn.miniapp.common.time.PlatformTime.businessNow(context.getBean(java.time.Clock.class)));context.getBean(ContentSafetyReviewMapper.class).insert(r);return log.getId();
    }
    @Test void staleLegacySearchDocumentsCannotExposeHiddenOrExpiredPosts() {
        long id = create("sentinelcommunity");
        passed(id);
        var search = context.getBean(SearchDocMapper.class);
        var visibility = new SearchDocMapper.Visibility(null, List.of());
        search.upsert(1, id, "sentinelcommunity", 1, cn.jualn.miniapp.common.time.PlatformTime.businessNow(context.getBean(java.time.Clock.class)));

        assertEquals(1, search.selectSearchResults("sentinelcommunity", 1, null, null, 20, visibility).size());
        db.update("UPDATE post SET admin_hidden=TRUE WHERE id=?", id);
        assertTrue(search.selectSearchResults("sentinelcommunity", 1, null, null, 20, visibility).isEmpty());
        assertTrue(search.selectTabCounts("sentinelcommunity", visibility).isEmpty());
        db.update("UPDATE post SET admin_hidden=FALSE,audit_status=0,temporary_visible_until=DATE_SUB(NOW(),INTERVAL 1 SECOND) WHERE id=?", id);
        assertTrue(search.selectSearchResults("sentinelcommunity", 1, null, null, 20, visibility).isEmpty());
    }
    @Test void reportNotificationNavigationSurvivesTheHttpConverter() {
        var target=new cn.jualn.miniapp.module.notify.model.NotificationContent.Target("MY_REPORT_DETAIL",null,null,null,null,null,null,null,"report-9");
        var item=new cn.jualn.miniapp.module.notify.service.inbox.NotificationStream.Item("notification-9","SYSTEM","POST_REPORT_RESOLVED",new cn.jualn.miniapp.module.notify.model.NotificationContent.Presentation("处理结果","请查看本人举报",null,null,null),null,null,target,null,"2026-10-31T10:00:00+08:00");
        var converter=org.mapstruct.factory.Mappers.getMapper(cn.jualn.miniapp.module.notify.web.inbox.NotificationCenterConverter.class);
        assertEquals("report-9",converter.item(item).target().reportId());
    }
    private long question(String text) {
        db.update("INSERT IGNORE INTO post_category(id,name) VALUES(99110,'qa')");db.update("INSERT IGNORE INTO post_category_type(category_id,post_type) VALUES(99110,'MENTOR_QA')");
        return community.create(CreatePostCommand.builder().postType(PostType.MENTOR_QA).categoryId(99110L).content(text).build(),null).id();
    }
    private void mentor(long user,String person) {
        var proof=new cn.jualn.miniapp.module.post.api.MentorQuestionFacts.Proof(user,person,"binding-"+person,"qualification-"+person,"1",java.time.OffsetDateTime.now(java.time.ZoneOffset.UTC),new cn.jualn.miniapp.module.post.api.MentorQuestionFacts.Profile("Original mentor","position","unit"));
        var d=new MentorQualification.Decision(MentorQualification.State.VALID,"{\"personId\":\""+person+"\"}",proof);
        when(context.getBean(MentorQualification.class).evaluate(user)).thenReturn(d);when(context.getBean(MentorQualification.class).forWrite(user)).thenReturn(d);
    }
    private long answer(long question,String version) {var c=comment(question,null,null,"formal answer");c.setQuestionVersion(version);return context.getBean(CommentService.class).createComment(c);}
    private void publish(long id) {new TransactionTemplate(context.getBean(DataSourceTransactionManager.class)).execute(tx->{context.getBean(CommentAuditCallback.class).activateCommentAfterAuditPass(id);return null;});}
    @Test void qaOrdinaryQuestionAndDiscussionDoNotNeedPersonAndFormalAnswerFreezesContent() {
        long id=question("question text");var summary=context.getBean(MentorQuestions.class).summary(id);assertEquals("UNANSWERED",summary.answerState());
        var edits=context.getBean(PostEditingService.class);var before=edits.get(id);
        UserContext.setUserId(99102L);mentor(99102,"original-person");long answer=answer(id,summary.questionVersion());
        assertEquals(0,context.getBean(MentorQuestions.class).summary(id).publicAnswerCount());publish(answer);assertEquals(1,context.getBean(MentorQuestions.class).summary(id).publicAnswerCount());
        UserContext.setUserId(99101L);assertEquals("/problems/mentor-question-content-locked",assertThrows(ContractProblemException.class,()->edits.edit(id,new EditPostCommand(null,"changed",null,null,null,Set.of("content")),before.etag())).getType());
        edits.edit(id,new EditPostCommand(null,null,null,List.of(),null,Set.of("topicIds")),before.etag());assertEquals(summary.questionVersion(),context.getBean(MentorQuestions.class).summary(id).questionVersion());
        long discussion=context.getBean(CommentService.class).createComment(comment(id,answer,answer,"ordinary discussion"));publish(discussion);
        var root=(cn.jualn.miniapp.module.comment.service.community.CommentThread.VisibleRoot)context.getBean(cn.jualn.miniapp.module.comment.service.community.CommentThreads.class).roots(id,null,20).getList().get(0);assertEquals("MENTOR_ANSWER",root.kind());assertEquals("Original mentor",root.mentorAnswer().profileAtAnswer().realName());assertFalse(root.mentorAnswer().firstPublishedAt().toInstant().isBefore(root.mentorAnswer().qualifiedAt().toInstant()));
        assertEquals("DISCUSSION",context.getBean(cn.jualn.miniapp.module.comment.service.community.CommentThreads.class).replies(id,answer,null,20,null).getList().get(0).kind());
        when(context.getBean(MentorQualification.class).evaluate(99102)).thenReturn(new MentorQualification.Decision(MentorQualification.State.INELIGIBLE,null));
        assertEquals("INACTIVE",context.getBean(MentorAnswers.class).attribution(answer).currentCertification().state());assertEquals(1,context.getBean(MentorQuestions.class).summary(id).publicAnswerCount());
        UserContext.setUserId(99102L);context.getBean(CommentService.class).removeComment(answer);assertEquals(0,context.getBean(MentorQuestions.class).summary(id).publicAnswerCount());assertTrue(context.getBean(MentorQuestions.class).summary(id).contentLocked());assertTrue(context.getBean(cn.jualn.miniapp.module.comment.service.community.CommentThreads.class).roots(id,null,20).getList().get(0) instanceof cn.jualn.miniapp.module.comment.service.community.CommentThread.PlaceholderRoot);
    }
    @Test void qaCompleteLegacyCandidateKeepsOriginalProofAtFirstPublication() {
        long id=question("legacy proof candidate");String version=context.getBean(MentorQuestions.class).summary(id).questionVersion();
        UserContext.setUserId(99102L);mentor(99102,"legacy-person");long candidate=answer(id,version);
        String full=db.queryForObject("SELECT CAST(mentor_attribution AS CHAR) FROM comment WHERE id=?",String.class,candidate);assertTrue(full.length()<=512);
        db.update("UPDATE comment SET mentor_evidence=mentor_attribution,mentor_attribution=NULL WHERE id=?",candidate);
        publish(candidate);assertNotNull(db.queryForObject("SELECT first_published_at FROM comment WHERE id=?",java.time.LocalDateTime.class,candidate));
        assertEquals(1,context.getBean(MentorQuestions.class).summary(id).publicAnswerCount());
        assertEquals("Original mentor",context.getBean(MentorAnswers.class).attribution(candidate).profileAtAnswer().realName());
    }
    @Test void qaVersionChangeAndQualificationRevocationCannotPublishOldCandidate() {
        long id=question("editable question");var questions=context.getBean(MentorQuestions.class);String version=questions.summary(id).questionVersion();
        UserContext.setUserId(99102L);mentor(99102,"candidate-person");long a=answer(id,version);
        UserContext.setUserId(99101L);var edits=context.getBean(PostEditingService.class);edits.edit(id,new EditPostCommand(null,"new question",null,null,null,Set.of("content")),edits.get(id).etag());
        assertNotEquals(version,questions.summary(id).questionVersion());publish(a);assertEquals(0,questions.summary(id).publicAnswerCount());assertEquals("QUESTION_CHANGED",db.queryForObject("SELECT submission_notice FROM comment WHERE id=?",String.class,a));
        UserContext.setUserId(99102L);assertThrows(ContractProblemException.class,()->answer(id,version));long b=answer(id,questions.summary(id).questionVersion());
        when(context.getBean(MentorQualification.class).forWrite(99102)).thenReturn(new MentorQualification.Decision(MentorQualification.State.INELIGIBLE,null));publish(b);assertEquals(0,questions.summary(id).publicAnswerCount());assertFalse(questions.summary(id).contentLocked());
    }
    @Test void qaPublicationAndQuestionEditRaceHaveOneConsistentWinner() throws Exception {
        long id=question("race original");String version=context.getBean(MentorQuestions.class).summary(id).questionVersion();UserContext.setUserId(99102L);mentor(99102,"race-person");long candidate=answer(id,version);
        UserContext.setUserId(99101L);var edits=context.getBean(PostEditingService.class);String tag=edits.get(id).etag();var pool=Executors.newFixedThreadPool(2);var start=new CountDownLatch(1);
        try {
            var edit=pool.submit(()->{UserContext.setUserId(99101L);try{start.await();edits.edit(id,new EditPostCommand(null,"race changed",null,null,null,Set.of("content")),tag);return true;}catch(ContractProblemException e){assertEquals("/problems/mentor-question-content-locked",e.getType());return false;}finally{UserContext.clear();}});
            var publication=pool.submit(()->{UserContext.setUserId(99102L);try{start.await();publish(candidate);return true;}finally{UserContext.clear();}});start.countDown();boolean edited=edit.get(20,TimeUnit.SECONDS);publication.get(20,TimeUnit.SECONDS);
            int status=db.queryForObject("SELECT status FROM comment WHERE id=?",Integer.class,candidate);String content=db.queryForObject("SELECT content FROM post WHERE id=?",String.class,id);
            if(edited){assertNotEquals(1,status);assertEquals("race changed",content);}else{assertEquals(1,status);assertEquals("race original",content);}
        } finally {pool.shutdownNow();}
    }
    @Test void qaPublishedAnswerRestorationUsesOriginalEvidenceAndDoesNotRepeatFirstNotification() {
        long id=question("historical answer");String version=context.getBean(MentorQuestions.class).summary(id).questionVersion();UserContext.setUserId(99102L);mentor(99102,"historic-person");long a=answer(id,version);
        var notify=context.getBean(cn.jualn.miniapp.module.notify.api.NotifyService.class);clearInvocations(notify);publish(a);publish(a);
        var disposition=cn.jualn.miniapp.module.comment.service.governance.ModerateCommentCommand.builder().operatorId(99101L).commentId(a).reason("proven hide and correction").build();var governance=context.getBean(CommentGovernanceService.class);governance.takeDownComment(disposition);
        when(context.getBean(MentorQualification.class).forWrite(99102)).thenReturn(new MentorQualification.Decision(MentorQualification.State.INELIGIBLE,null));when(context.getBean(MentorQualification.class).evaluate(99102)).thenReturn(new MentorQualification.Decision(MentorQualification.State.INELIGIBLE,null));
        governance.restoreComment(disposition);assertEquals(1,context.getBean(MentorQuestions.class).summary(id).publicAnswerCount());assertEquals("INACTIVE",context.getBean(MentorAnswers.class).attribution(a).currentCertification().state());
        var calls=org.mockito.Mockito.mockingDetails(notify).getInvocations().stream().filter(i->i.getMethod().getName().equals("processNotificationPayload")).map(i->(cn.jualn.miniapp.module.notify.payload.NotifyPayload)i.getArgument(0)).filter(x->x.getType()==cn.jualn.miniapp.module.notify.model.NotifyType.POST_COMMENTED).count();assertEquals(1,calls);
    }
    @Test void qaAnswerFilteringIsBeforePaginationAndBoundToTheCursor() {
        long answered=question("filter answered"),unanswered=question("filter unanswered");UserContext.setUserId(99102L);mentor(99102,"filter-person");long a=answer(answered,context.getBean(MentorQuestions.class).summary(answered).questionVersion());publish(a);UserContext.setUserId(99101L);
        var queries=context.getBean(PostQueries.class);var q=new PostFeedQuery();q.setPostType("MENTOR_QA");q.setAnswerState("ANSWERED");q.setPageSize(1);var first=(cn.jualn.miniapp.module.post.service.query.PostFeedPage)queries.pagePost(q);assertEquals(answered,first.getList().get(0).getId());
        if(first.getCursor()!=null){q.setCursor(first.getCursor());q.setAnswerState("UNANSWERED");assertThrows(ContractProblemException.class,()->queries.pagePost(q));}
        q.setCursor(null);q.setAnswerState("UNANSWERED");assertEquals(unanswered,queries.pagePost(q).getList().get(0).getId());
        q.setPostType("NORMAL");assertThrows(ContractProblemException.class,()->queries.pagePost(q));
        assertTrue(community.mine(null,50).items().stream().allMatch(x->"NORMAL".equals(x.post().getPostType())));assertTrue(community.mine(null,50,"MENTOR_QA").items().stream().anyMatch(x->x.post().getId()==answered));
    }
    @Test void qaNonMentorCannotForgeRootAndUnknownHistoryCannotBecomeZeroAnswers() {
        long id=question("source boundaries");String version=context.getBean(MentorQuestions.class).summary(id).questionVersion();
        var irrelevant=comment(id,1L,1L,"ordinary");irrelevant.setQuestionVersion(version);
        assertEquals(400,assertThrows(ContractProblemException.class,()->context.getBean(CommentService.class).createComment(irrelevant)).getStatus().value());
        assertThrows(Exception.class,()->context.getBean(com.fasterxml.jackson.databind.ObjectMapper.class).readValue("{\"content\":\"forged\",\"personId\":\"forged\"}",cn.jualn.miniapp.module.comment.web.CommentCreateRequest.class));
        var qualifications=context.getBean(MentorQualification.class);
        when(qualifications.forWrite(99101)).thenReturn(new MentorQualification.Decision(MentorQualification.State.INELIGIBLE,null));
        assertEquals("/problems/mentor-answer-forbidden",assertThrows(ContractProblemException.class,()->answer(id,version)).getType());
        assertEquals(0,db.queryForObject("SELECT COUNT(*) FROM comment WHERE target_type=1 AND target_id=?",Integer.class,id));
        when(qualifications.forWrite(99101)).thenReturn(new MentorQualification.Decision(MentorQualification.State.UNAVAILABLE,null));
        assertEquals(503,assertThrows(ContractProblemException.class,()->answer(id,version)).getStatus().value());
        db.update("UPDATE post SET question_version=NULL WHERE id=?",id);
        assertEquals(503,assertThrows(ContractProblemException.class,()->context.getBean(MentorQuestions.class).summary(id)).getStatus().value());
        db.update("UPDATE post SET question_version=? WHERE id=?",version,id);
    }
    @Test void qaConcurrentMentorsCountOnceEachAndCurrentCertificationDoesNotRewriteHistory() throws Exception {
        long id=question("multiple mentors");String version=context.getBean(MentorQuestions.class).summary(id).questionVersion();
        mentor(99101,"first-person");long first=answer(id,version);UserContext.setUserId(99102L);mentor(99102,"second-person");long second=answer(id,version);
        var pool=Executors.newFixedThreadPool(2);var start=new CountDownLatch(1);
        try {var a=pool.submit(()->{start.await();publish(first);return true;});var b=pool.submit(()->{start.await();publish(second);return true;});start.countDown();a.get(20,TimeUnit.SECONDS);b.get(20,TimeUnit.SECONDS);} finally{pool.shutdownNow();}
        publish(first);publish(second);assertEquals(2,context.getBean(MentorQuestions.class).summary(id).publicAnswerCount());
        mentor(99102,"rebound-person");assertEquals("INACTIVE",context.getBean(MentorAnswers.class).attribution(second).currentCertification().state());
        when(context.getBean(MentorQualification.class).evaluate(99102)).thenReturn(new MentorQualification.Decision(MentorQualification.State.UNAVAILABLE,null));
        var historical=context.getBean(MentorAnswers.class).attribution(second);assertEquals("UNAVAILABLE",historical.currentCertification().state());assertEquals("Original mentor",historical.profileAtAnswer().realName());
        assertEquals(2,context.getBean(MentorQuestions.class).summary(id).publicAnswerCount());
        db.update("UPDATE comment SET question_version='unproven-version' WHERE id=?",second);
        assertEquals(503,assertThrows(ContractProblemException.class,()->context.getBean(MentorQuestions.class).summary(id)).getStatus().value());
        db.update("UPDATE comment SET question_version=? WHERE id=?",version,second);
        db.update("UPDATE post SET admin_hidden=TRUE,question_content_locked=FALSE WHERE id=?",id);
        assertEquals(503,assertThrows(ContractProblemException.class,()->context.getBean(MentorQuestions.class).summary(id)).getStatus().value());
        db.update("UPDATE post SET admin_hidden=FALSE,question_content_locked=TRUE WHERE id=?",id);
    }
    @Test void qaRealQualificationPolicyCapturesOriginalProfileAndRollsBackWhenSourceExpiresAtCommit() {
        var facts=mock(cn.jualn.miniapp.module.person.mapper.PersonMapper.class);var profiles=mock(cn.jualn.miniapp.module.person.mapper.ManagedPersonMapper.class);var qualifications=mock(cn.jualn.miniapp.module.person.mapper.QualificationMapper.class);var accounts=mock(cn.jualn.miniapp.module.authorization.service.access.TransactionalAuthorization.class);
        var at=java.time.LocalDateTime.now(java.time.ZoneOffset.UTC);when(facts.now()).thenReturn(at);
        var binding=new cn.jualn.miniapp.module.person.entity.ManagedPersonRows.Binding();binding.setId("trusted-binding");binding.setPersonId("original-policy-person");binding.setUserId(99102);binding.setStatus("ACTIVE");binding.setVerificationMethod("ADMIN_MANUAL");binding.setSourceReference("approved evidence");when(profiles.accountBinding(99102)).thenReturn(binding);when(profiles.confirmedAdminBinding("trusted-binding")).thenReturn(1L);
        var profile=new cn.jualn.miniapp.module.person.entity.ManagedPersonRows.Profile();profile.setId(binding.getPersonId());profile.setStatus("ACTIVE");profile.setRealName("Original source name");when(profiles.profile(binding.getPersonId())).thenReturn(profile);
        var mentor=new cn.jualn.miniapp.module.person.entity.QualificationRows.Mentor();mentor.setPersonId(binding.getPersonId());mentor.setRealName(profile.getRealName());mentor.setPosition("position");mentor.setAffiliation("unit");mentor.setQualificationId("trusted-qualification");mentor.setQualificationState("APPROVED");mentor.setValidFrom(at.minusDays(1));mentor.setValidUntil(at.plusDays(1));mentor.setVerifiedAt(at.minusDays(1));mentor.setVerifiedBy(99101L);mentor.setVerificationReference("approved ref");when(qualifications.mentor(binding.getPersonId())).thenReturn(mentor);
        when(accounts.current(eq(99102L),any())).thenReturn(new cn.jualn.miniapp.module.authorization.model.RbacModels.Decision(99102,cn.jualn.miniapp.module.authorization.model.RbacModels.Source.ASSIGNMENT,"test","test",at,true,List.of()));
        var actual=new cn.jualn.miniapp.module.person.service.qualification.PersistentMentorQualification(qualifications,facts,profiles,accounts);long id=question("source rollback");
        assertThrows(ContractProblemException.class,()->new TransactionTemplate(context.getBean(DataSourceTransactionManager.class)).execute(tx->{var d=actual.forWrite(99102);assertTrue(d.valid());assertEquals("Original source name",d.proof().profileAtAnswer().realName());new JdbcTemplate(context.getBean(DataSource.class)).update("UPDATE post SET question_content_locked=TRUE WHERE id=?",id);mentor.setValidUntil(at);return null;}));
        assertFalse(context.getBean(MentorQuestions.class).summary(id).contentLocked());mentor.setValidUntil(at.plusDays(1));binding.setVerificationMethod("SELF_CLAIM");
        new TransactionTemplate(context.getBean(DataSourceTransactionManager.class)).execute(tx->{assertEquals(MentorQualification.State.UNAVAILABLE,actual.forWrite(99102).state());return null;});
        binding.setVerificationMethod("ADMIN_MANUAL");when(facts.corruptSource()).thenReturn(1L);new TransactionTemplate(context.getBean(DataSourceTransactionManager.class)).execute(tx->{assertEquals(MentorQualification.State.UNAVAILABLE,actual.forWrite(99102).state());return null;});
    }
    @Test void httpQaProjectionsContainVersionIdentityAndOrdinaryDiscussionKind() throws Exception {
        question("dictionary seed");var json=context.getBean(com.fasterxml.jackson.databind.ObjectMapper.class);
        var mvc=org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup(
            new cn.jualn.miniapp.module.post.web.PostController(context.getBean(PostService.class),community,context.getBean(PostQueries.class),context.getBean(TestMediaService.class),context.getBean(cn.jualn.miniapp.module.post.web.PostConverter.class),context.getBean(PostEditingService.class),org.mockito.Mockito.mock(cn.jualn.miniapp.module.post.service.growth.GrowthRecordAccess.class),org.mockito.Mockito.mock(cn.jualn.miniapp.module.post.service.growth.GrowthRecordService.class)),
            new cn.jualn.miniapp.module.post.web.PersonalPostController(community,context.getBean(SavedPosts.class)),new cn.jualn.miniapp.module.comment.web.CommentController(context.getBean(cn.jualn.miniapp.module.comment.service.community.CommentThreads.class), context.getBean(CommentService.class),context.getBean(CommunityCommentService.class),context.getBean(PostPublicAccess.class),mock(CommentQueries.class),context.getBean(TestMediaService.class),org.mapstruct.factory.Mappers.getMapper(cn.jualn.miniapp.module.comment.web.CommentConverter.class)),new cn.jualn.miniapp.module.comment.web.PersonalCommentController(context.getBean(cn.jualn.miniapp.module.comment.service.community.CommentThreads.class), context.getBean(CommunityCommentService.class)))
            .setControllerAdvice(new cn.jualn.miniapp.common.exception.GlobalExceptionHandler()).setMessageConverters(new org.springframework.http.converter.json.MappingJackson2HttpMessageConverter(json)).build();
        var created=mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/v1/post").contentType("application/json").content("{\"postType\":\"MENTOR_QA\",\"categoryId\":\"99110\",\"content\":\"HTTP question\"}")).andReturn();capture("PostResult",created);
        var body=json.readTree(created.getResponse().getContentAsString());long id=body.get("id").asLong();String version=body.get("qaSummary").get("questionVersion").asText();
        capture("MyPost",mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/v1/users/me/posts/"+id)).andReturn());capture("MyPostPage",mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/v1/users/me/posts").param("postType","MENTOR_QA")).andReturn());
        UserContext.setUserId(99102L);mentor(99102,"http-original-person");var accepted=mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/v1/comment").contentType("application/json").content("{\"targetType\":\"POST\",\"targetId\":\""+id+"\",\"questionVersion\":\""+version+"\",\"content\":\"HTTP formal answer\"}")).andReturn();capture("PostCommentIdResult",accepted);long answer=json.readTree(accepted.getResponse().getContentAsString()).get("commentId").asLong();
        capture("MyPostComment",mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/v1/users/me/post-comments/"+answer)).andReturn());publish(answer);
        capture("PostThreadResult",mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/v1/comment").param("targetType","POST").param("targetId",Long.toString(id)).param("representation","thread")).andReturn());
        capture("PostCommentContext",mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/v1/comment/"+answer+"/context").param("postId",Long.toString(id))).andReturn());
        capture("PostResult",mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/v1/post/"+id)).andReturn());
    }
    private long privateFile(long post,String key) {
        var file=new cn.jualn.miniapp.module.media.entity.MediaUploadRecord();file.setObjectKey(key);file.setUserId(99101L);file.setTargetType(1);file.setStatus(1);file.setBoundTargetId(post);file.setCleanupAfter(cn.jualn.miniapp.common.time.PlatformTime.businessNow(context.getBean(java.time.Clock.class)).plusHours(1));file.setRetryCount(0);file.setDeclaredKind("VERIFIED");file.setDeclaredContentType("image/png");file.setDeclaredSizeBytes(6L);
        context.getBean(cn.jualn.miniapp.module.media.mapper.MediaUploadRecordMapper.class).insert(file);
        db.update("INSERT INTO media_attachment(target_type,target_id,type,kind,object_key,url,sort_order) VALUES(1,?,2,'IMAGE',?,'https://api.example/controlled',0)",post,key);return file.getId();
    }
    @Test void controlledMediaRevokesEveryNewReadAndDoesNotSharePrivatePreviews() throws Exception {
        long post=create("controlled image");passed(post);String key="post/retained/99101/"+UUID.randomUUID();long file=privateFile(post,key);
        var content=context.getBean(cn.jualn.miniapp.module.media.service.delivery.MediaContentService.class);
        assertNotNull(content.require(file,null,false));
        db.update("UPDATE post SET admin_hidden=TRUE WHERE id=?",post);
        assertEquals(404,assertThrows(ContractProblemException.class,()->content.require(file,null,false)).getStatus().value());
        assertNotNull(content.require(file,99101L,false));assertThrows(ContractProblemException.class,()->content.require(file,99102L,false));
        db.update("UPDATE post SET admin_hidden=FALSE WHERE id=?",post);
        db.update("DELETE FROM media_attachment WHERE object_key=?",key);assertThrows(ContractProblemException.class,()->content.require(file,null,false));
        db.update("UPDATE media_upload_record SET status=0,bound_target_id=NULL WHERE id=?",file);assertNotNull(content.require(file,99101L,false));
        assertThrows(ContractProblemException.class,()->content.require(file,null,false));
        db.update("UPDATE media_upload_record SET cleanup_started_at=NOW(6) WHERE id=?",file);assertThrows(ContractProblemException.class,()->content.require(file,99101L,false));
    }
    @Test void controlledCommentImageChecksNodeRootAndSubjectInsteadOfOnlyFileOwnership() {
        long post=create("comment image");passed(post);var writer=context.getBean(CommentService.class);long root=writer.createComment(comment(post,null,null,"root"));publish(root);UserContext.setUserId(99102L);long reply=writer.createComment(comment(post,root,root,"image reply"));publish(reply);
        String key="comment/retained/99102/"+UUID.randomUUID();long file=privateFile(post,key);
        db.update("DELETE FROM media_attachment WHERE object_key=?",key);db.update("UPDATE media_upload_record SET user_id=99102,target_type=4,bound_target_id=? WHERE id=?",reply,file);db.update("UPDATE comment SET image_object_key=?,image_url='https://api.example/controlled' WHERE id=?",key,reply);
        var content=context.getBean(cn.jualn.miniapp.module.media.service.delivery.MediaContentService.class);assertNotNull(content.require(file,null,false));
        UserContext.setUserId(99101L);writer.removeComment(root);assertNotNull(content.require(file,null,false));
        db.update("UPDATE comment SET status=4 WHERE id=?",reply);assertThrows(ContractProblemException.class,()->content.require(file,null,false));
        assertNotNull(content.require(file,99102L,false));assertThrows(ContractProblemException.class,()->content.require(file,99101L,false));
        db.update("UPDATE post SET admin_hidden=TRUE WHERE id=?",post);assertThrows(RuntimeException.class,()->content.require(file,99102L,false));
    }
    @Test void controlledMediaStreamsBoundedRangesAndHeadWithoutProviderOrSharedCache() throws Exception {
        long post=create("range image");passed(post);String key="post/retained/99101/"+UUID.randomUUID();long file=privateFile(post,key);
        var cos=mock(cn.jualn.miniapp.third.cos.client.CosClient.class);var closed=new java.util.concurrent.atomic.AtomicBoolean();
        when(cos.openObject(eq(key),anyLong(),anyLong())).thenAnswer(i->{long start=i.getArgument(1),end=i.getArgument(2);var object=new com.qcloud.cos.model.COSObject();var metadata=new com.qcloud.cos.model.ObjectMetadata();metadata.setContentLength(end-start+1);object.setObjectMetadata(metadata);object.setObjectContent(new java.io.ByteArrayInputStream(java.util.Arrays.copyOfRange(new byte[]{0,1,2,3,4,5},(int)start,(int)end+1)){public void close()throws java.io.IOException{closed.set(true);super.close();}});return object;});
        var mvc=org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup(new cn.jualn.miniapp.module.media.web.delivery.MediaContentController(context.getBean(cn.jualn.miniapp.module.media.service.delivery.MediaContentService.class),cos)).setControllerAdvice(new cn.jualn.miniapp.common.exception.GlobalExceptionHandler()).build();
        String url="/v1/media/files/"+file+"/content";
        var part=mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(url).header("Range","bytes=1-3")).andReturn().getResponse();assertEquals(206,part.getStatus());assertArrayEquals(new byte[]{1,2,3},part.getContentAsByteArray());assertEquals("bytes 1-3/6",part.getHeader("Content-Range"));assertEquals("no-store",part.getHeader("Cache-Control"));assertTrue(closed.get());
        clearInvocations(cos);assertEquals(200,mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head(url)).andReturn().getResponse().getStatus());verifyNoInteractions(cos);
        assertEquals(416,mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(url).header("Range","bytes=8-9")).andReturn().getResponse().getStatus());verifyNoInteractions(cos);
        db.update("UPDATE post SET deleted_at=NOW(6) WHERE id=?",post);assertEquals(404,mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(url).header("Range","bytes=1-3")).andReturn().getResponse().getStatus());verifyNoInteractions(cos);
        db.update("DELETE FROM media_attachment WHERE object_key=?",key);
    }
    @Test void httpRepresentationsMatchTheCurrentContract() throws Exception {
        var json=context.getBean(com.fasterxml.jackson.databind.ObjectMapper.class);
        var mvc=org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup(
            new cn.jualn.miniapp.module.post.web.PostController(context.getBean(PostService.class),community,mock(PostQueries.class),context.getBean(TestMediaService.class),org.mapstruct.factory.Mappers.getMapper(cn.jualn.miniapp.module.post.web.PostConverter.class),context.getBean(PostEditingService.class),org.mockito.Mockito.mock(cn.jualn.miniapp.module.post.service.growth.GrowthRecordAccess.class),org.mockito.Mockito.mock(cn.jualn.miniapp.module.post.service.growth.GrowthRecordService.class)),
            new cn.jualn.miniapp.module.post.web.PersonalPostController(community,context.getBean(SavedPosts.class)),
            new cn.jualn.miniapp.module.comment.web.CommentController(context.getBean(cn.jualn.miniapp.module.comment.service.community.CommentThreads.class), context.getBean(CommentService.class),context.getBean(CommunityCommentService.class),context.getBean(PostPublicAccess.class),mock(CommentQueries.class),context.getBean(TestMediaService.class),org.mapstruct.factory.Mappers.getMapper(cn.jualn.miniapp.module.comment.web.CommentConverter.class)),
            new cn.jualn.miniapp.module.comment.web.PersonalCommentController(context.getBean(cn.jualn.miniapp.module.comment.service.community.CommentThreads.class), context.getBean(CommunityCommentService.class)),new cn.jualn.miniapp.module.interact.web.legacy.InteractController(context.getBean(InteractionCounts.class),context.getBean(InteractionLikeQueries.class),context.getBean(InteractionLikes.class),context.getBean(InteractionShares.class),context.getBean(InteractionViews.class)))
            .setControllerAdvice(new cn.jualn.miniapp.common.exception.GlobalExceptionHandler()).setMessageConverters(new org.springframework.http.converter.json.MappingJackson2HttpMessageConverter(json)).build();
        var created=mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/v1/post").header("Idempotency-Key","http-intent").contentType("application/json").content("{\"content\":\"http body\"}")).andReturn();
        capture("PostResult",created);long id=json.readTree(created.getResponse().getContentAsString()).get("id").asLong();
        capture("MyPost",mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/v1/users/me/posts/"+id)).andReturn());
        capture("MyPostPage",mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/v1/users/me/posts")).andReturn());
        capture("PostSubmission",mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/v1/users/me/posts/creation-receipt").param("key","http-intent")).andReturn());
        capture("PostFavoriteState",mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/v1/post/"+id+"/favorite")).andReturn());
        capture("PostFavoritePage",mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/v1/users/me/post-favorites")).andReturn());
        context.getBean(InteractionViews.class).view(TargetType.POST,id);
        capture("PostInteractionCountResult",mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/v1/interact/view/count").param("targetType","POST").param("targetId",Long.toString(id))).andReturn());
        capture("PostViewHistoryPage",mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/v1/users/me/post-view-history")).andReturn());
        var rootResult=mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/v1/comment").header("Idempotency-Key","http-comment").contentType("application/json").content("{\"targetType\":\"POST\",\"targetId\":\""+id+"\",\"content\":\"comment\"}")).andReturn();
        capture("PostCommentIdResult",rootResult);long root=json.readTree(rootResult.getResponse().getContentAsString()).get("commentId").asLong();
        capture("MyPostComment",mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/v1/users/me/post-comments/"+root)).andReturn());
        capture("MyPostCommentPage",mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/v1/users/me/post-comments")).andReturn());
        capture("PostCommentSubmission",mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/v1/users/me/post-comments/creation-receipt").param("key","http-comment")).andReturn());
        new TransactionTemplate(context.getBean(DataSourceTransactionManager.class)).execute(tx->{context.getBean(CommentAuditCallback.class).activateCommentAfterAuditPass(root);return null;});
        capture("PostThreadResult",mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/v1/comment").param("targetType","POST").param("targetId",Long.toString(id)).param("representation","thread")).andReturn());
        capture("PostCommentContext",mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/v1/comment/"+root+"/context").param("postId",Long.toString(id))).andReturn());
    }
    static void capture(String schema,org.springframework.test.web.servlet.MvcResult response)throws Exception {
        assertEquals(200,response.getResponse().getStatus(),response.getResponse().getContentAsString());
        captures.add(Map.of("schema",schema,"body",context.getBean(com.fasterxml.jackson.databind.ObjectMapper.class).readTree(response.getResponse().getContentAsString())));
    }

    @Configuration @EnableTransactionManagement
    @Import({ContentModeration.class, cn.jualn.miniapp.config.TimeConfig.class,cn.jualn.miniapp.module.media.service.delivery.MediaContentService.class,PostMediaContentPolicy.class,CommentMediaContentPolicy.class,PostQueries.class,PostCursorCodec.class,MentorQuestions.class,MentorAnswers.class,CommentGovernanceService.class,PostCommunityService.class,CommunitySubmissions.class,SavedPosts.class,cn.jualn.miniapp.module.post.service.personal.PersonalPostDetails.class,PostServiceImpl.class,PostPublicAccess.class,PostEditingService.class,PostRepresentationTags.class,
        CommunityCommentService.class,cn.jualn.miniapp.module.comment.service.community.CommunityVisibility.class,cn.jualn.miniapp.module.comment.service.community.CommentThreads.class,CommentServiceImpl.class,CommentTargetAccess.class,PostQaCommentPolicy.class,PostCommentPermissions.class,
        CommentCounters.class,CommentAuditCallback.class,PostInteractionSubject.class,CommunitySafetyStates.class,AutomaticAuditHistory.class,InteractionViews.class,InteractionAccess.class,InteractionCounts.class,InteractionLikeQueries.class,InteractionLikes.class,InteractionShares.class,cn.jualn.miniapp.module.interact.service.like.LikeCache.class,cn.jualn.miniapp.module.interact.service.like.LikeNotifications.class,cn.jualn.miniapp.module.post.service.notification.PublishedPostFacts.class,cn.jualn.miniapp.module.comment.service.notification.PublishedCommentFacts.class,PostGovernanceService.class,PostCommunityNotifications.class,PostCategoryMaintenance.class,cn.jualn.miniapp.module.report.service.casework.ReportCaseDecisions.class,cn.jualn.miniapp.module.report.service.personal.PersonalReports.class,cn.jualn.miniapp.module.report.service.casework.ReportResolutionFacts.class})
    @cn.jualn.miniapp.module.post.OrdinaryGrowthTestConfiguration.Fixture
    static class Config {
        @Bean DataSource source(){var ds=new DriverManagerDataSource(System.getProperty("community.test.jdbcUrl")+"?allowPublicKeyRetrieval=true&sslMode=DISABLED&serverTimezone=Asia/Shanghai","root","");var properties=new java.util.Properties();properties.setProperty("sessionVariables","time_zone='+08:00'");ds.setConnectionProperties(properties);return ds;}
        @Bean DataSourceTransactionManager transactions(DataSource ds){return new DataSourceTransactionManager(ds);}
        @Bean SqlSessionFactory sessions(DataSource ds)throws Exception{var f=new MybatisSqlSessionFactoryBean();f.setDataSource(ds);var c=new MybatisConfiguration();c.setMapUnderscoreToCamelCase(true);f.setConfiguration(c);f.setPlugins(new PageStatements());var g=new com.baomidou.mybatisplus.core.config.GlobalConfig();g.setMetaObjectHandler(new cn.jualn.miniapp.config.MybatisPlusConfig().metaObjectHandler(java.time.Clock.systemUTC()));g.setDbConfig(new com.baomidou.mybatisplus.core.config.GlobalConfig.DbConfig());g.getDbConfig().setLogicNotDeleteValue("NULL");g.getDbConfig().setLogicDeleteValue("NOW()");f.setGlobalConfig(g);f.setMapperLocations(new ClassPathResource("mapper/RbacMapper.xml"),new ClassPathResource("mapper/UserProfileMapper.xml"),new ClassPathResource("mapper/PostOrganizationMapper.xml"),new ClassPathResource("mapper/MentorAnswerEvidence.xml"), new ClassPathResource("mapper/MentorQuestionMapper.xml"), new ClassPathResource("mapper/ContentSafetyReviewMapper.xml"), new ClassPathResource("mapper/PostCommunityMapper.xml"), new ClassPathResource("mapper/GrowthRecordMapper.xml"), new ClassPathResource("mapper/PostMapper.xml"),new ClassPathResource("mapper/CommentMapper.xml"),new ClassPathResource("mapper/CommunityCommentMapper.xml"),new ClassPathResource("mapper/ReportMapper.xml"), new ClassPathResource("mapper/ReportResolutionMapper.xml"),new ClassPathResource("mapper/LikeRecordMapper.xml"),new ClassPathResource("mapper/ActivityAudienceProjection.xml"),new ClassPathResource("mapper/SearchDocMapper.xml"),new ClassPathResource("mapper/AdminContentMapper.xml"));return f.getObject();}
        <T> MapperFactoryBean<T> mapper(Class<T> t,SqlSessionFactory s){var f=new MapperFactoryBean<>(t);f.setSqlSessionFactory(s);return f;}
        @Bean MapperFactoryBean<cn.jualn.miniapp.module.content.mapper.AdminContentMapper> adminContent(SqlSessionFactory s){return mapper(cn.jualn.miniapp.module.content.mapper.AdminContentMapper.class,s);}
        @Bean MapperFactoryBean<PostMapper> posts(SqlSessionFactory s){return mapper(PostMapper.class,s);}
        @Bean MapperFactoryBean<PostCommunityMapper> community(SqlSessionFactory s){return mapper(PostCommunityMapper.class,s);}
        @Bean MapperFactoryBean<CommentMapper> comments(SqlSessionFactory s){return mapper(CommentMapper.class,s);}
        @Bean MapperFactoryBean<CommunityCommentMapper> communityComments(SqlSessionFactory s){return mapper(CommunityCommentMapper.class,s);}
        @Bean MapperFactoryBean<ContentSafetyReviewMapper> reviews(SqlSessionFactory s){return mapper(ContentSafetyReviewMapper.class,s);}
        @Bean MapperFactoryBean<ContentAuditLogMapper> logs(SqlSessionFactory s){return mapper(ContentAuditLogMapper.class,s);}
        @Bean MapperFactoryBean<PostInteractionMapper> interactions(SqlSessionFactory s){return mapper(PostInteractionMapper.class,s);}
        @Bean com.fasterxml.jackson.databind.ObjectMapper json(){return new cn.jualn.miniapp.config.JacksonConfig().objectMapper(new org.springframework.http.converter.json.Jackson2ObjectMapperBuilder());}
        @Bean MapperFactoryBean<PostOrganizationMapper> organizationRows(SqlSessionFactory s){return mapper(PostOrganizationMapper.class,s);}
        @Bean PostOrganizationService organization(PostOrganizationMapper mapper,PostRepresentationTags tags,PostCursorCodec cursors){return new PostOrganizationService(mock(PostDictionaryAuthorization.class),mapper,tags,cursors,mock(cn.jualn.miniapp.module.admin.operation.service.AdminOperationLogService.class));}
        @Bean TestMediaService media(){var m=mock(TestMediaService.class);when(m.prepareNewAttachments(any(),any())).thenAnswer(i->i.getArgument(1));when(m.listAttachments(any(),any())).thenReturn(List.of());when(m.listSimpleAttachments(any(),any())).thenReturn(List.of());return m;}
        @Bean PostProjectionMapper postProjectionMapper() { return org.mapstruct.factory.Mappers.getMapper(PostProjectionMapper.class); }
        @Bean cn.jualn.miniapp.module.post.web.PostConverter postConverter(){return org.mapstruct.factory.Mappers.getMapper(cn.jualn.miniapp.module.post.web.PostConverter.class);}
        @Bean PublicProfiles users(){var u=mock(PublicProfiles.class);when(u.getSimpleInfo(anyLong())).thenAnswer(i->cn.jualn.miniapp.module.user.model.UserBrief.builder().id(i.getArgument(0)).nickname("synthetic").build());when(u.requireBriefs(any())).thenAnswer(i -> u.batchGetSimple(i.getArgument(0)));when(u.batchGetSimple(any())).thenAnswer(i->{var out=new HashMap<Long,cn.jualn.miniapp.module.user.model.UserBrief>();for(Long id:(java.util.Collection<Long>)i.getArgument(0))out.put(id,cn.jualn.miniapp.module.user.model.UserBrief.builder().id(id).nickname("synthetic").build());return out;});return u;}
        @Bean UserAccountService accounts(){var s=mock(UserAccountService.class);when(s.canWriteCommunityContent(anyLong())).thenReturn(true);return s;}
        @Bean PostSafetyChecks safety(){return mock(PostSafetyChecks.class);}
        @Bean MentorQualification mentor(){var m=mock(MentorQualification.class);when(m.currentForOriginal(anyLong(),anyString())).thenAnswer(i->m.evaluate(i.getArgument(0)));return m;}
        @Bean cn.jualn.miniapp.module.media.api.MediaEvidencePolicy evidencePolicy() {
            return (type, target, actor) -> false;
        }
        @Bean cn.jualn.miniapp.module.authorization.service.access.BusinessAuthorizationLease lease() {
            return new cn.jualn.miniapp.module.authorization.service.access.BusinessAuthorizationLease(
                    mock(cn.jualn.miniapp.module.authorization.service.access.TransactionalAuthorization.class),
                    mock(cn.jualn.miniapp.module.authorization.service.access.RbacAuthorizationReader.class));
        }
        @Bean cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization authorization(){return mock(cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization.class);}
        @Bean org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory redisConnection(){return new org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory("127.0.0.1",16381);}
        @Bean cn.jualn.miniapp.infrastructure.cache.RedisPendingDeltas deltas(org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory c) {
            return new cn.jualn.miniapp.infrastructure.cache.RedisPendingDeltas(new cn.jualn.miniapp.config.RedisConfig().redisTemplate(c));
        }
        @Bean cn.jualn.miniapp.infrastructure.cache.RedisService redis(org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory c){return new cn.jualn.miniapp.infrastructure.cache.RedisService(new cn.jualn.miniapp.config.RedisConfig().redisTemplate(c));}
        @Bean AuditReservationService reservation(){var r=mock(AuditReservationService.class);when(r.reserveAuditLogs(any())).thenReturn(cn.jualn.miniapp.module.audit.api.AuditReservationResult.builder().textAuditLogId(1L).build());return r;}
        @Bean ContentSafetyInvalidation invalidation(){return mock(ContentSafetyInvalidation.class);}
        @Bean ArticleComments canonical(){return mock(ArticleComments.class);}
        @Bean cn.jualn.miniapp.module.article.service.interaction.ArticleInteractions articles(){return mock(cn.jualn.miniapp.module.article.service.interaction.ArticleInteractions.class);}
        @Bean cn.jualn.miniapp.module.activity.service.query.ActivityPublicAccess activityAccess(){return mock(cn.jualn.miniapp.module.activity.service.query.ActivityPublicAccess.class);}
        @Bean cn.jualn.miniapp.module.publicevent.service.query.PublicEventPublicAccess eventAccess(){return mock(cn.jualn.miniapp.module.publicevent.service.query.PublicEventPublicAccess.class);}
        @Bean cn.jualn.miniapp.module.activity.service.interaction.ActivityInteractionSubject activities(){return mock(cn.jualn.miniapp.module.activity.service.interaction.ActivityInteractionSubject.class);}
        @Bean cn.jualn.miniapp.module.publicevent.service.interaction.PublicEventInteractionSubject events(){return mock(cn.jualn.miniapp.module.publicevent.service.interaction.PublicEventInteractionSubject.class);}
        @Bean InteractionSubjects subjects(PostInteractionSubject s){return new InteractionSubjects(List.of(s));}
        @Bean cn.jualn.miniapp.module.notify.api.NotifyService notifications(){return mock(cn.jualn.miniapp.module.notify.api.NotifyService.class);}
        @Bean cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal audit(){return mock(cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal.class);}
        @Bean MapperFactoryBean<cn.jualn.miniapp.module.report.mapper.ReportMapper> reports(SqlSessionFactory s){return mapper(cn.jualn.miniapp.module.report.mapper.ReportMapper.class,s);}
        @Bean MapperFactoryBean<cn.jualn.miniapp.module.report.mapper.ReportResolutionMapper> resolutions(SqlSessionFactory s){return mapper(cn.jualn.miniapp.module.report.mapper.ReportResolutionMapper.class,s);}
        @Bean cn.jualn.miniapp.common.mapper.EnumConverter enums(){return new cn.jualn.miniapp.common.mapper.EnumConverter();}
        @Bean cn.jualn.miniapp.module.subject.service.SubjectExistenceService existence(){return mock(cn.jualn.miniapp.module.subject.service.SubjectExistenceService.class);}
        @Bean ReportTargetAuthorization reportTargets() {
            return mock(ReportTargetAuthorization.class);
        }
        @Bean AdminContentDetails managedContentDetails() {
            var details = mock(AdminContentDetails.class);
            when(details.getContentDetailForReport(any(), anyLong())).thenAnswer(call -> {
                long id = call.getArgument(1);
                String sql = call.getArgument(0) == AdminContentType.POST
                        ? "SELECT admin_hidden FROM post WHERE id=?"
                        : "SELECT status=4 FROM comment WHERE id=?";
                boolean hidden = Boolean.TRUE.equals(db.queryForObject(sql, Boolean.class, id));
                var detail = new AdminContentDetail();
                detail.setStatus(hidden ? "removed" : "published");
                detail.setAvailableActions(hidden ? List.of() : List.of("take-down"));
                return detail;
            });
            return details;
        }
        @Bean MapperFactoryBean<LikeRecordMapper> likeRecords(SqlSessionFactory s){return mapper(LikeRecordMapper.class,s);}
        @Bean MapperFactoryBean<ShareRecordMapper> shareRecords(SqlSessionFactory s){return mapper(ShareRecordMapper.class,s);}
        @Bean ArticleCommentNotifications articleCommentNotifications(){return mock(ArticleCommentNotifications.class);}
        @Bean MapperFactoryBean<cn.jualn.miniapp.module.authorization.mapper.RbacMapper> catalogRows(SqlSessionFactory s) {
            return mapper(cn.jualn.miniapp.module.authorization.mapper.RbacMapper.class, s);
        }
        @Bean MapperFactoryBean<cn.jualn.miniapp.module.user.mapper.UserProfileMapper> accountRows(SqlSessionFactory s){return mapper(cn.jualn.miniapp.module.user.mapper.UserProfileMapper.class,s);}
        @Bean MapperFactoryBean<cn.jualn.miniapp.module.search.mapper.SearchDocMapper> searchRows(SqlSessionFactory s){return mapper(cn.jualn.miniapp.module.search.mapper.SearchDocMapper.class,s);}
        @Bean MapperFactoryBean<cn.jualn.miniapp.module.post.mapper.MentorQuestionMapper> questionRows(SqlSessionFactory s){return mapper(cn.jualn.miniapp.module.post.mapper.MentorQuestionMapper.class,s);}
        @Bean MapperFactoryBean<cn.jualn.miniapp.module.media.mapper.MediaUploadRecordMapper> fileRows(SqlSessionFactory s){return mapper(cn.jualn.miniapp.module.media.mapper.MediaUploadRecordMapper.class,s);}
        @Bean MapperFactoryBean<cn.jualn.miniapp.module.media.mapper.MediaAttachmentMapper> attachmentRows(SqlSessionFactory s){return mapper(cn.jualn.miniapp.module.media.mapper.MediaAttachmentMapper.class,s);}
        @Bean ViewLogMapper viewLogs(){return mock(ViewLogMapper.class);}
    }
}
