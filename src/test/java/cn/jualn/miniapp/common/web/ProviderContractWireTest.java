package cn.jualn.miniapp.common.web;

import cn.jualn.miniapp.module.notify.service.inbox.NotificationStream;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.exception.GlobalExceptionHandler;
import cn.jualn.miniapp.common.exception.RateLimitedException;
import cn.jualn.miniapp.config.JacksonConfig;
import cn.jualn.miniapp.module.auth.web.login.AuthController;
import cn.jualn.miniapp.module.auth.service.session.OrdinarySessions;
import cn.jualn.miniapp.module.auth.service.login.MiniProgramLogin;
import cn.jualn.miniapp.module.auth.service.login.LoginAttemptLimiter;
import cn.jualn.miniapp.module.comment.service.author.CreateCommentCommand;
import cn.jualn.miniapp.module.comment.web.CommentController;
import cn.jualn.miniapp.module.comment.web.CommentConverter;
import cn.jualn.miniapp.module.comment.service.query.CommentQueries;
import cn.jualn.miniapp.module.comment.service.author.CommentService;
import cn.jualn.miniapp.module.comment.service.community.CommunityCommentService;
import cn.jualn.miniapp.module.media.api.MediaService;
import cn.jualn.miniapp.module.notify.model.NotificationContent;
import cn.jualn.miniapp.module.notify.web.inbox.CanonicalNotificationController;
import cn.jualn.miniapp.module.notify.web.catalog.NotificationCatalogConverter;
import cn.jualn.miniapp.module.notify.web.inbox.NotificationCenterConverter;
import cn.jualn.miniapp.module.notify.web.personal.NotificationPersonalConverter;
import cn.jualn.miniapp.module.notify.service.capability.NotificationCapabilityQueries;
import cn.jualn.miniapp.module.notify.service.capability.NotificationCatalogQueries;
import cn.jualn.miniapp.module.notify.service.inbox.NotificationCenterService;
import cn.jualn.miniapp.module.notify.service.inbox.PersonalNotificationInbox;
import cn.jualn.miniapp.module.notify.service.preference.NotificationPreferences;
import cn.jualn.miniapp.module.post.api.CommunityLifecycle;
import cn.jualn.miniapp.module.post.PostProblems;
import cn.jualn.miniapp.module.post.service.community.CommunityPost;
import cn.jualn.miniapp.module.post.model.PostDetail;
import cn.jualn.miniapp.module.post.service.author.EditablePost;
import cn.jualn.miniapp.module.post.model.VersionedPostValue;
import cn.jualn.miniapp.module.post.model.PostWritePermission;
import cn.jualn.miniapp.module.post.web.PostController;
import cn.jualn.miniapp.module.post.web.PostConverter;
import cn.jualn.miniapp.module.post.service.growth.GrowthRecordAccess;
import cn.jualn.miniapp.module.post.service.growth.GrowthRecordService;
import cn.jualn.miniapp.module.post.service.community.PostCommunityService;
import cn.jualn.miniapp.module.post.service.author.PostEditingService;
import cn.jualn.miniapp.module.post.service.access.PostPublicAccess;
import cn.jualn.miniapp.module.post.service.query.PostQueries;
import cn.jualn.miniapp.module.post.service.author.PostService;
import cn.jualn.miniapp.module.report.service.personal.PersonalReport;
import cn.jualn.miniapp.module.report.web.personal.ReportController;
import cn.jualn.miniapp.module.report.service.personal.PersonalReports;
import cn.jualn.miniapp.module.user.bo.UserSimpleBO;
import cn.jualn.miniapp.web.SessionNoStoreFilter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ProviderContractWireTest {
    @Test
    void writesReturnDeclaredStatusHeadersAndBody() throws Exception {
        var reports = mock(PersonalReports.class);
        var auth = mock(OrdinarySessions.class);
        var attempts = mock(LoginAttemptLimiter.class);
        doThrow(new RateLimitedException("Too many login attempts", 30)).when(attempts).require(anyString());
        doNothing().doThrow(new ContractProblemException(HttpStatus.SERVICE_UNAVAILABLE,
                "/problems/authentication-unavailable", "Session termination cannot be confirmed")).when(auth).logout();
        when(reports.createReport(any())).thenReturn(PersonalReport.builder().id(42L).build());
        var posts = mock(PostService.class);
        var community = mock(PostCommunityService.class);
        var editing = mock(PostEditingService.class);
        when(editing.edit(eq(7L), any(), nullable(String.class))).thenAnswer(call -> {
            PostProblems.match(call.getArgument(2), "\"current\"");
            return new VersionedPostValue<>(new EditablePost(7L, "NORMAL", null, "Edited post",
                    List.of(), null, List.of()), "\"edited\"");
        });
        var inbox = mock(NotificationCenterService.class);
        var comments = mock(CommentService.class);
        when(comments.acceptComment(any())).thenAnswer(call -> {
            CreateCommentCommand command = call.getArgument(0);
            return new CommentService.AcceptedComment(19L, command.getTargetType(), command.getTargetId(),
                    command.getParentId(), OffsetDateTime.parse("2026-12-10T12:00:00+08:00"));
        });
        var item = new NotificationStream.Item("15", "INTERACTION", "POST_COMMENTED",
                new NotificationContent.Presentation("Comment added", "Preview", null, null, null),
                null, null, new NotificationContent.Target("POST_DETAIL", "7", "19", null, null),
                null, "2026-12-10T12:00:00+08:00");
        when(inbox.list(any())).thenReturn(
                new NotificationStream.Page(List.of(item), "next-page", true, "head"),
                new NotificationStream.Page(List.of(), null, false, "head"));
        when(inbox.get("15")).thenReturn(item);
        var submission = new CommunityPost.Submission(7L, new CommunityLifecycle(
                OffsetDateTime.parse("2026-12-10T12:00:00+08:00"), "v1", null, "PRIVATE", "CHECKING",
                false, false, null), List.of("VIEW"), null);
        when(community.create(any(), org.mockito.ArgumentMatchers.eq("wire-example"))).thenReturn(submission);
        when(community.mine(7L)).thenReturn(new CommunityPost.Mine(PostDetail.builder()
                .id(7L).postType("NORMAL").content("Synthetic post").liked(false)
                .commentPermission(PostWritePermission.allowed())
                .author(UserSimpleBO.builder().id(8L).build()).attachments(List.of()).topics(List.of())
                .likeCount(0).viewCount(0).commentCount(0).build(), submission));
        var mapper = new JacksonConfig().objectMapper(new Jackson2ObjectMapperBuilder());
        var mvc = MockMvcBuilders.standaloneSetup(
                new AuthController(mock(MiniProgramLogin.class), auth, attempts),
                new ReportController(reports),
                new PostController(posts, community, mock(PostQueries.class),
                        mock(MediaService.class), Mappers.getMapper(PostConverter.class), editing,
                        mock(GrowthRecordAccess.class), mock(GrowthRecordService.class)),
                new CommentController(org.mockito.Mockito.mock(cn.jualn.miniapp.module.comment.service.community.CommentThreads.class), comments, mock(CommunityCommentService.class), mock(PostPublicAccess.class),
                        mock(CommentQueries.class), mock(MediaService.class), Mappers.getMapper(CommentConverter.class)),
                new CanonicalNotificationController(mock(PersonalNotificationInbox.class),
                        mock(NotificationPreferences.class), mock(NotificationCapabilityQueries.class),
                        new NotificationPersonalConverter(), inbox, Mappers.getMapper(NotificationCenterConverter.class),
                        mock(NotificationCatalogQueries.class), Mappers.getMapper(NotificationCatalogConverter.class)))
                .setControllerAdvice(new GlobalExceptionHandler())
                .addFilters(new cn.jualn.miniapp.module.post.web.PostNoStoreFilter(), new SessionNoStoreFilter())
                .setMessageConverters(new MappingJackson2HttpMessageConverter(mapper)).build();

        var logout = mvc.perform(post("/v1/auth/logout")).andExpect(status().isNoContent())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content().bytes(new byte[0])).andReturn();
        var uncertainLogout = mvc.perform(post("/v1/auth/logout")).andExpect(status().isServiceUnavailable())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.type").value("/problems/authentication-unavailable")).andReturn();
        var throttledLogin = mvc.perform(post("/v1/auth/login").contentType("application/json")
                        .content("{\"code\":\"test-code\"}"))
                .andExpect(status().isTooManyRequests()).andExpect(header().string("Retry-After", "30"))
                .andExpect(jsonPath("$.type").value("/problems/rate-limited")).andReturn();

        var created = mvc.perform(post("/v1/reports").contentType("application/json")
                        .content("{\"targetType\":\"POST\",\"targetId\":\"7\",\"reason\":\"OTHER\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/v1/reports/me/42"))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.reportId").value("42")).andReturn();
        var invalid = mvc.perform(post("/v1/reports").contentType("application/json").content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.type").value("/problems/validation-error"))
                .andExpect(jsonPath("$.errors").isNotEmpty()).andReturn();
        var acceptedPost = mvc.perform(post("/v1/post").contentType("application/json")
                        .header("Idempotency-Key", "wire-example").content("{\"content\":\"Synthetic post\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string("Location", "/v1/users/me/posts/7"))
                .andExpect(jsonPath("$.id").value("7"))
                .andExpect(jsonPath("$.submission.id").value("7")).andReturn();
        var deleted = mvc.perform(delete("/v1/post/7"))
                .andExpect(status().isNoContent())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content().bytes(new byte[0]))
                .andExpect(header().doesNotExist("Content-Type")).andReturn();
        verify(posts).removePost(7L);

        var editBody = "{\"content\":\"Edited post\"}";
        var edited = mvc.perform(patch("/v1/post/7").contentType("application/json").content(editBody)
                        .header("If-Match", "\"current\""))
                .andExpect(status().isOk()).andExpect(header().string("ETag", "\"edited\""))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().string("Vary", "Authorization"))
                .andExpect(jsonPath("$.id").value("7")).andReturn();
        var stale = mvc.perform(patch("/v1/post/7").contentType("application/json").content(editBody)
                        .header("If-Match", "\"old\""))
                .andExpect(status().isPreconditionFailed())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.type").value("/problems/revision-mismatch")).andReturn();
        var missingTag = mvc.perform(post("/v1/post/7:edit").contentType("application/json").content(editBody))
                .andExpect(status().is(428)).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.type").value("/problems/revision-required")).andReturn();

        var notifications = "/v1/users/me/notifications";
        var firstPage = mvc.perform(get(notifications)).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.items[0].id").value("15"))
                .andExpect(jsonPath("$.nextCursor").value("next-page"))
                .andExpect(jsonPath("$.hasMore").doesNotExist()).andReturn();
        var lastPage = mvc.perform(get(notifications).param("cursor", "next-page")).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.nextCursor").doesNotExist()).andReturn();
        var notification = mvc.perform(get(notifications + "/15")).andExpect(status().isOk())
                .andExpect(jsonPath("$.target.postId").value("7")).andReturn();

        var activityComment = submitComment(mvc, TargetType.ACTIVITY, "24");
        var publicEventComment = submitComment(mvc, TargetType.EXAM, "25");

        var output = Path.of("target/provider-http/responses.json");
        Files.createDirectories(output.getParent());
        mapper.writeValue(output.toFile(), List.of(
                snapshot(logout, "/v1/auth/logout"), snapshot(uncertainLogout, "/v1/auth/logout"),
                snapshot(throttledLogin, "/v1/auth/login"),
                snapshot(created, "/v1/reports"), snapshot(invalid, "/v1/reports"),
                snapshot(acceptedPost, "/v1/post"), snapshot(deleted, "/v1/post/{postId}"),
                snapshot(edited, "/v1/post/{postId}"), snapshot(stale, "/v1/post/{postId}"),
                snapshot(missingTag, "/v1/post/{postId}:edit"),
                snapshot(firstPage, notifications), snapshot(lastPage, notifications),
                snapshot(notification, notifications + "/{notificationId}"),
                snapshot(activityComment, "/v1/comment"), snapshot(publicEventComment, "/v1/comment")));
    }

    private MvcResult submitComment(org.springframework.test.web.servlet.MockMvc mvc, TargetType type,
                                    String targetId) throws Exception {
        return mvc.perform(post("/v1/comment").contentType("application/json")
                        .content("{\"targetType\":\"%s\",\"targetId\":\"%s\",\"content\":\"Comment\"}"
                                .formatted(type, targetId)))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.commentId").value("19"))
                .andExpect(jsonPath("$.submission.id").value("19"))
                .andExpect(jsonPath("$.submission.targetType").value(type.name()))
                .andExpect(jsonPath("$.submission.targetId").value(targetId))
                .andExpect(jsonPath("$.submission.parentId").hasJsonPath())
                .andExpect(jsonPath("$.submission.postId").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.submission.visibility").value("PRIVATE"))
                .andExpect(jsonPath("$.submission.safety").value("CHECKING")).andReturn();
    }

    private Map<String, Object> snapshot(MvcResult result, String template) throws Exception {
        var response = result.getResponse();
        var headers = new LinkedHashMap<String, String>();
        response.getHeaderNames().forEach(name -> headers.put(name, response.getHeader(name)));
        return Map.of("method", result.getRequest().getMethod(), "path", result.getRequest().getRequestURI(),
                "template", template, "status", response.getStatus(), "headers", headers,
                "body", response.getContentAsString());
    }
}
