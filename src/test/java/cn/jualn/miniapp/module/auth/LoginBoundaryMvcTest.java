package cn.jualn.miniapp.module.auth;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.exception.GlobalExceptionHandler;
import cn.jualn.miniapp.config.JacksonConfig;
import cn.jualn.miniapp.module.auth.web.login.AuthController;
import cn.jualn.miniapp.module.auth.web.login.MobileWebAuthController;
import cn.jualn.miniapp.module.auth.service.invitation.MobileWebInvitations;
import cn.jualn.miniapp.module.auth.service.login.LoginAttemptLimiter;
import cn.jualn.miniapp.module.auth.service.login.LoginResult;
import cn.jualn.miniapp.module.auth.service.login.MiniProgramLogin;
import cn.jualn.miniapp.module.auth.service.login.MobileWebLogin;
import cn.jualn.miniapp.module.auth.service.session.OrdinarySessions;
import cn.jualn.miniapp.module.user.api.LoginAccount;
import cn.jualn.miniapp.third.wx.client.WxClient;
import cn.jualn.miniapp.third.wx.dto.identity.MiniSessionResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Real MVC and application JSON. No provider, Redis or account store is contacted. */
class LoginBoundaryMvcTest {
    private static final String CODE = "synthetic_invitation_code_01";
    private final LoginAccount account = new LoginAccount(9007199254740993L, null, null);
    private final MiniProgramLogin miniProgram = mock(MiniProgramLogin.class);
    private final OrdinarySessions sessions = mock(OrdinarySessions.class);
    private final LoginAttemptLimiter limiter = mock(LoginAttemptLimiter.class);
    private final MobileWebInvitations invitations = mock(MobileWebInvitations.class);
    private final WxClient wx = mock(WxClient.class);
    private final ObjectMapper json = new JacksonConfig().objectMapper(new Jackson2ObjectMapperBuilder());
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new AuthController(miniProgram, sessions, limiter),
                    new MobileWebAuthController(new MobileWebLogin(invitations, limiter, wx, sessions)))
            .setControllerAdvice(new GlobalExceptionHandler())
            .setMessageConverters(new MappingJackson2HttpMessageConverter(json)).build();

    @Test void miniProgramAliasesReturnTheSameUnwrappedRepresentationIncludingNulls() throws Exception {
        when(miniProgram.login("once")).thenReturn(new LoginResult("issued", account));
        for (String path : new String[]{"/v1/auth/login", "/v1/auth"}) {
            var response = mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"code\":\"once\"}"))
                    .andExpect(status().isOk()).andReturn().getResponse();
            assertEquals(json.readTree("""
                    {"token":"issued","userInfo":{"id":"9007199254740993","nickname":null,"avatarUrl":null}}
                    """), json.readTree(response.getContentAsByteArray()));
        }
        verify(limiter, times(2)).require("127.0.0.1");
        verify(miniProgram, times(2)).login("once");
        verifyNoInteractions(invitations, wx);
    }

    @Test void enrollAndBindKeepDistinctSessionChannelsAndProviderOrder() throws Exception {
        var mini = new MiniSessionResponse();
        mini.setOpenid("wx-id");
        when(wx.getMiniSession("once")).thenReturn(mini);
        when(invitations.enroll(CODE, "student", "001")).thenReturn(account);
        when(invitations.bind(CODE, "wx-id")).thenReturn(account);
        String hash = MobileWebInvitations.hash(CODE);
        when(sessions.startSession(account.id(), hash)).thenReturn("web");
        when(sessions.startSession(account.id(), null)).thenReturn("mini");
        mvc.perform(post(MobileWebAuthController.ENROLL).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"realName":"student","studentNumber":"001","invitationCode":"%s"}
                                """.formatted(CODE)))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.code").value(200)).andExpect(jsonPath("$.data.token").value("web"))
                .andExpect(jsonPath("$.data.userInfo.id").value("9007199254740993"));
        verifyNoInteractions(wx);
        mvc.perform(post(MobileWebAuthController.BIND).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code":"once","invitationCode":"%s"}
                                """.formatted(CODE)))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.code").value(200)).andExpect(jsonPath("$.data.token").value("mini"))
                .andExpect(jsonPath("$.data.userInfo.id").value("9007199254740993"));
        var order = inOrder(invitations, limiter, wx, sessions);
        order.verify(invitations).requireEnrollmentEnabled();
        order.verify(limiter).require("127.0.0.1");
        order.verify(invitations).enroll(CODE, "student", "001");
        order.verify(sessions).startSession(account.id(), hash);
        order.verify(invitations).requireBindingEnabled();
        order.verify(limiter).require("127.0.0.1");
        order.verify(wx).getMiniSession("once");
        order.verify(invitations).bind(CODE, "wx-id");
        order.verify(sessions).startSession(account.id(), null);
    }

    @Test void closedBindingDoesNotContactProviderOrMintSession() throws Exception {
        doThrow(ContractProblemException.notFound("Invitation entry closed")).when(invitations).requireBindingEnabled();
        mvc.perform(post(MobileWebAuthController.BIND).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code":"once","invitationCode":"%s"}
                                """.formatted(CODE)))
                .andExpect(status().isNotFound());
        verifyNoInteractions(limiter, wx, sessions);
    }
}
