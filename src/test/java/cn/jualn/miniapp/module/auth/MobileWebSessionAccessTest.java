package cn.jualn.miniapp.module.auth;

import cn.dev33.satoken.stp.StpLogic;
import cn.dev33.satoken.stp.StpUtil;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.auth.service.MobileWebInvitations;
import cn.jualn.miniapp.module.auth.service.impl.AuthServiceImpl;
import cn.jualn.miniapp.web.MobileWebSessionAccess;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MobileWebSessionAccessTest {
    @Test
    void mobileCredentialsCannotActivateAdminLoginAndStopWorkingWhenWebCloses() {
        var invitations = mock(MobileWebInvitations.class);
        var posts = mock(cn.jualn.miniapp.module.post.service.PostPublicAccess.class);
        when(posts.isQa(22L)).thenReturn(true);
        var access = new MobileWebSessionAccess(invitations, posts, mock(cn.jualn.miniapp.module.comment.service.CommentTargetAccess.class));
        var original = StpUtil.getStpLogic();
        var logic = mock(StpLogic.class);
        when(logic.getTokenValue()).thenReturn("web-session");
        when(logic.getExtra("web-session", AuthServiceImpl.CHANNEL)).thenReturn(AuthServiceImpl.MOBILE_WEB);
        when(logic.getExtra("web-session", AuthServiceImpl.MOBILE_INVITATION)).thenReturn("old-invitation-hash");
        when(logic.getLoginIdAsLong()).thenReturn(42L);
        when(invitations.enabled()).thenReturn(true);
        StpUtil.setStpLogic(logic);
        try {
            assertDoesNotThrow(() -> check(access, "POST", "/v1/activities/8/registrations"));
            verify(invitations).requireActiveSession(42L, "old-invitation-hash");
            assertDoesNotThrow(() -> check(access, "GET", "/v1/articles/8/mobile-presentation"));
            assertEquals(HttpStatus.FORBIDDEN,
                    assertThrows(ContractProblemException.class, () -> check(access, "POST", "/v1/articles/8/mobile-presentation")).getStatus());
            assertDoesNotThrow(() -> check(access, "GET", "/v1/post/22"));
            assertEquals(HttpStatus.FORBIDDEN,
                    assertThrows(ContractProblemException.class, () -> check(access, "GET", "/v1/post/23")).getStatus());
            assertDoesNotThrow(() -> check(access, "POST", "/v1/users/me/learning-task-assignments/14:confirm"));
            assertDoesNotThrow(() -> check(access, "GET", "/v1/users/me/points/files/00000000-0000-0000-0000-000000000004/access"));
            assertDoesNotThrow(() -> check(access, "GET", "/v1/growth-records/22/mobile-pdfs"));
            assertDoesNotThrow(() -> check(access, "GET", "/v1/growth-records/22/mobile-pdfs/1/content"));
            assertDoesNotThrow(() -> check(access, "HEAD", "/v1/growth-records/22/mobile-pdfs/1/content"));
            assertEquals(HttpStatus.FORBIDDEN,
                    assertThrows(ContractProblemException.class,
                            () -> check(access, "POST", "/v1/growth-records/22/mobile-pdfs")).getStatus());
            // interaction-targets: comment read + write
            assertDoesNotThrow(() -> check(access, "GET", "/v1/interaction-targets/ARTICLE/8/comments"));
            assertDoesNotThrow(() -> check(access, "POST", "/v1/interaction-targets/ARTICLE/8/comments"));
            assertDoesNotThrow(() -> check(access, "DELETE", "/v1/interaction-targets/ARTICLE/8/comments/3"));
            // interaction-targets: like
            assertDoesNotThrow(() -> check(access, "GET", "/v1/interaction-targets/ARTICLE/8/like"));
            assertDoesNotThrow(() -> check(access, "PUT", "/v1/interaction-targets/COMMENT/5/like"));
            assertDoesNotThrow(() -> check(access, "DELETE", "/v1/interaction-targets/COMMENT/5/like"));
            // interaction-targets: view
            assertDoesNotThrow(() -> check(access, "POST", "/v1/interaction-targets/ARTICLE/8/views"));
            for (String path : new String[]{"/v1/admin/auth/qr-login-scans:confirm", "/v1/users/me/profile"}) {
                assertEquals(HttpStatus.FORBIDDEN,
                        assertThrows(ContractProblemException.class, () -> check(access, "POST", path)).getStatus());
            }
            when(invitations.enabled()).thenReturn(false);
            assertEquals(HttpStatus.UNAUTHORIZED,
                    assertThrows(ContractProblemException.class, () -> check(access, "GET", "/v1/users/me/activity-registrations")).getStatus());
            assertDoesNotThrow(() -> check(access, "POST", "/v1/auth/logout"));
        } finally {
            StpUtil.setStpLogic(original);
        }
    }

    private static void check(MobileWebSessionAccess access, String method, String path) {
        var request = new MockHttpServletRequest(method, path);
        request.addHeader("Authorization", "Bearer web-session");
        access.check(request, path);
    }
}
