package cn.jualn.miniapp.web;

import cn.dev33.satoken.exception.NotLoginException;
import cn.dev33.satoken.jwt.exception.SaJwtException;
import cn.dev33.satoken.stp.StpUtil;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.auth.service.MobileWebInvitations;
import cn.jualn.miniapp.module.auth.service.impl.AuthServiceImpl;
import cn.jualn.miniapp.module.comment.service.CommentTargetAccess;
import cn.jualn.miniapp.module.post.service.PostPublicAccess;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.regex.Pattern;
import java.util.Arrays;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class MobileWebSessionAccess {
    private static final Pattern DISPLAY = Pattern.compile(
            "/v1/(home/summary|article-categories|(articles|activities|official-contents)(/[1-9][0-9]{0,18})?|articles/[1-9][0-9]{0,18}/mobile-presentation|attachments/[1-9][0-9]{0,18})");
    private static final Pattern REGISTRATION = Pattern.compile("/v1/activities/[1-9][0-9]{0,18}/registrations");
    private static final Pattern QA_POST = Pattern.compile("/v1/(?:post|users/me/posts)/([1-9][0-9]{0,18})");
    private static final Pattern GROWTH_ITEM = Pattern.compile("/v1/growth-records/[1-9][0-9]{0,18}");
    private static final Set<String> GROWTH_READS = Set.of("/v1/growth-records", "/v1/users/me/growth-records",
            "/v1/users/me/growth-publishing-context");
    private static final Set<String> GROWTH_WRITES = Set.of("/v1/growth-records", "/v1/growth-media/uploads", "/v1/growth-media");
    private static final String ID = "[1-9][0-9]{0,18}";
    private static final String UUID = "[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}";
    private static final Pattern MEDIA_CONTENT = Pattern.compile("/v1/media/files/" + ID + "/content");
    private static final Pattern GROWTH_PDFS = Pattern.compile("/v1/growth-records/" + ID + "/mobile-pdfs");
    private static final Pattern GROWTH_PDF_CONTENT = Pattern.compile("/v1/growth-records/" + ID + "/mobile-pdfs/[1-9]/content");
    private static final Pattern QA_COMMENT = Pattern.compile("/v1/(?:comment|users/me/post-comments)/(" + ID + ")");
    private static final Pattern QA_CONTEXT = Pattern.compile("/v1/comment/(" + ID + ")/context");
    private static final Pattern POST_ITEM = Pattern.compile("/v1/post/(" + ID + ")");
    private static final Pattern POST_EDIT = Pattern.compile("/v1/post/(" + ID + "):edit");
    private static final Pattern POINTS_READ = Pattern.compile("/v1/users/me/points/(eligibility|accepting-organizations|summary|ledger|applications(/" + ID + ")?|files/" + UUID + "(/access)?)");
    private static final Pattern POINTS_WRITE = Pattern.compile("/v1/users/me/points/(file-upload-credentials|files|applications|applications/" + ID + ":close)");
    private static final String LEARNING_ASSIGNMENT = "/v1/users/me/learning-task-assignments/" + ID;
    private static final Pattern LEARNING_READ = Pattern.compile(LEARNING_ASSIGNMENT + "(/submissions(/" + ID + ")?|/files/" + ID + "(/access)?)?");
    private static final Pattern LEARNING_WRITE = Pattern.compile(LEARNING_ASSIGNMENT + "(:confirm|/submissions|/file-upload-credentials|/files)");
    private static final Pattern INTERACTION_COMMENT = Pattern.compile("/v1/interaction-targets/ARTICLE/" + ID + "/comments");
    private static final Pattern INTERACTION_COMMENT_ITEM = Pattern.compile("/v1/interaction-targets/ARTICLE/" + ID + "/comments/" + ID);
    private static final Pattern INTERACTION_LIKE = Pattern.compile("/v1/interaction-targets/(ARTICLE|COMMENT)/" + ID + "/like");
    private static final Pattern INTERACTION_VIEW = Pattern.compile("/v1/interaction-targets/ARTICLE/" + ID + "/views");
    private final MobileWebInvitations invitations;
    private final PostPublicAccess posts;
    private final CommentTargetAccess comments;

    public void check(HttpServletRequest request, String path) {
        if (request.getHeader("Authorization") == null || !path.startsWith("/v1/") && !path.startsWith("/timeline/")) return;
        String token = StpUtil.getTokenValue();
        if (token == null) return;
        try {
            if (!AuthServiceImpl.MOBILE_WEB.equals(StpUtil.getStpLogic().getExtra(token, AuthServiceImpl.CHANNEL))) return;
        } catch (NotLoginException | SaJwtException failure) {
            return; // Route-specific authentication still handles other tokens.
        }
        String method = request.getMethod();
        if ("POST".equals(method) && "/v1/auth/logout".equals(path)) return;
        if (!invitations.enabled())
            throw new ContractProblemException(HttpStatus.UNAUTHORIZED, "/problems/unauthorized", "Web session closed");
        StpUtil.checkLogin();
        Object invitation = StpUtil.getStpLogic().getExtra(token, AuthServiceImpl.MOBILE_INVITATION);
        if (!(invitation instanceof String invitationHash))
            throw new ContractProblemException(HttpStatus.UNAUTHORIZED, "/problems/unauthorized", "Web session closed");
        invitations.requireActiveSession(StpUtil.getLoginIdAsLong(), invitationHash);
        cn.jualn.miniapp.common.web.MobileWebRequest.mark(request);

        if ("GET".equals(method) && (DISPLAY.matcher(path).matches() || "/v1/users/me/person-binding".equals(path)
                || "/v1/users/me/activity-registrations".equals(path))) return;
        if ("POST".equals(method) && REGISTRATION.matcher(path).matches()) return;
        if (("GET".equals(method) || "PUT".equals(method) || "DELETE".equals(method)) && path.endsWith("/me")
                && REGISTRATION.matcher(path.substring(0, path.length() - 3)).matches()) return;
        if ("GET".equals(method) && (GROWTH_READS.contains(path) || GROWTH_ITEM.matcher(path).matches() || qaRead(request, path))) return;
        if ("POST".equals(method) && (GROWTH_WRITES.contains(path) || "/v1/post".equals(path) || "/v1/comment".equals(path)
                || "/v1/media/upload/credential".equals(path))) return;
        if ("GET".equals(method) && (POINTS_READ.matcher(path).matches() || LEARNING_READ.matcher(path).matches()
                || "/v1/users/me/learning-tasks".equals(path))) return;
        if ("POST".equals(method) && (POINTS_WRITE.matcher(path).matches() || LEARNING_WRITE.matcher(path).matches())) return;
        if (("GET".equals(method) || "HEAD".equals(method)) && MEDIA_CONTENT.matcher(path).matches()) return;
        if ("GET".equals(method) && GROWTH_PDFS.matcher(path).matches()) return;
        if (("GET".equals(method) || "HEAD".equals(method)) && GROWTH_PDF_CONTENT.matcher(path).matches()) return;
        if ("DELETE".equals(method) && ownContentDelete(path)) return;
        if (("PATCH".equals(method) && webPost(POST_ITEM.matcher(path))) || ("POST".equals(method) && webPost(POST_EDIT.matcher(path)))) return;
        if ("GET".equals(method) && INTERACTION_COMMENT.matcher(path).matches()) return;
        if ("POST".equals(method) && INTERACTION_COMMENT.matcher(path).matches()) return;
        if ("DELETE".equals(method) && INTERACTION_COMMENT_ITEM.matcher(path).matches()) return;
        if (("GET".equals(method) || "PUT".equals(method) || "DELETE".equals(method)) && INTERACTION_LIKE.matcher(path).matches()) return;
        if ("POST".equals(method) && INTERACTION_VIEW.matcher(path).matches()) return;
        throw new ContractProblemException(HttpStatus.FORBIDDEN, "/problems/forbidden", "Operation unavailable to this Web session");
    }

    private boolean qaRead(HttpServletRequest request, String path) {
        if (Set.of("/v1/post", "/v1/users/me/posts", "/v1/users/me/post-comments", "/v1/post-categories").contains(path))
            return Arrays.equals(request.getParameterValues("postType"), new String[]{"MENTOR_QA"});
        if ("/v1/topics".equals(path)) return true;
        var post = QA_POST.matcher(path);
        if (post.matches()) return posts.isQa(asId(post.group(1))) || path.startsWith("/v1/post/")
                && Arrays.equals(request.getParameterValues("view"), new String[]{"edit"}) && posts.isGrowth(asId(post.group(1)));
        if (Set.of("/v1/comment", "/v1/comment/replies").contains(path)) {
            var target = request.getParameterValues("targetId");
            return Arrays.equals(request.getParameterValues("targetType"), new String[]{"POST"}) && target != null
                    && target.length == 1 && posts.isQa(asId(target[0]));
        }
        var comment = QA_COMMENT.matcher(path);
        if (path.startsWith("/v1/users/me/post-comments/") && comment.matches()) return comments.isQaPostComment(asId(comment.group(1)));
        var context = QA_CONTEXT.matcher(path);
        if (context.matches()) {
            var subject = request.getParameterValues("postId");
            return subject != null && subject.length == 1 && posts.isQa(asId(subject[0]))
                    && comments.isQaPostComment(asId(context.group(1)));
        }
        return false;
    }

    private boolean ownContentDelete(String path) {
        var post = POST_ITEM.matcher(path);
        if (webPost(post)) return true;
        var comment = QA_COMMENT.matcher(path);
        return path.startsWith("/v1/comment/") && comment.matches() && comments.isQaPostComment(asId(comment.group(1)));
    }

    private boolean webPost(java.util.regex.Matcher post) {
        if (!post.matches()) return false;
        long id = asId(post.group(1));
        return posts.isQa(id) || posts.isGrowth(id);
    }

    private static long asId(String value) {
        try { return Long.parseLong(value); }
        catch (NumberFormatException invalid) { return 0; }
    }
}
