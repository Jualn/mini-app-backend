package cn.jualn.miniapp.module.wx.web.binding;

import cn.jualn.miniapp.common.constant.UserContext;
import cn.jualn.miniapp.config.JacksonConfig;
import cn.jualn.miniapp.module.wx.service.binding.WxBindService;
import cn.jualn.miniapp.module.wx.service.oauth.WxMpOauthService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Existing client compatibility, not a decision to publish or retire any of these routes. */
class WxBindingRepresentationTest {
    private final WxBindService binding = mock(WxBindService.class);
    private final WxMpOauthService oauth = mock(WxMpOauthService.class);
    private final ObjectMapper json = new JacksonConfig().objectMapper(new Jackson2ObjectMapperBuilder());
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new WxBindController(binding, oauth))
            .setMessageConverters(new MappingJackson2HttpMessageConverter(json)).build();

    @AfterEach void clearUser() {
        UserContext.clear();
    }

    @Test void qrKeepsLegacyEnvelopeAndBusinessLocalExpiry() throws Exception {
        UserContext.setUserId(42L);
        when(binding.createBindQr(42L)).thenReturn(new WxBindService.BindQrInfo(
                "scene", "ticket", "https://test.invalid/qr", LocalDateTime.of(2026, 1, 2, 3, 4, 5)));
        var response = mvc.perform(get("/v1/wx/bind/qrcode")).andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200)).andReturn().getResponse();
        assertEquals(json.readTree("""
                {"scene":"scene","ticket":"ticket","qrUrl":"https://test.invalid/qr","expireAt":"2026-01-02 03:04:05"}
                """), json.readTree(response.getContentAsByteArray()).get("data"));
    }

    @Test void statusKeepsBothAliasesButOauthUrlIsNotWrapped() throws Exception {
        UserContext.setUserId(42L);
        for (boolean bound : new boolean[] {true, false}) {
            when(binding.isBound(42L)).thenReturn(bound);
            mvc.perform(get("/v1/wx/bind/status")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(200))
                    .andExpect(jsonPath("$.data.bound").value(bound))
                    .andExpect(jsonPath("$.data.mpBind").value(bound));
        }
        when(oauth.buildBindOauthUrl(42L)).thenReturn("https://test.invalid/oauth");
        var response = mvc.perform(get("/v1/wx/bind/oauth-url")).andExpect(status().isOk())
                .andReturn().getResponse();
        assertEquals(json.readTree("{\"url\":\"https://test.invalid/oauth\"}"),
                json.readTree(response.getContentAsByteArray()));
    }
}
