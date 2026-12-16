package cn.jualn.miniapp.module.wx.web.binding;

import cn.jualn.miniapp.common.constant.UserContext;
import cn.jualn.miniapp.config.JacksonConfig;
import cn.jualn.miniapp.module.wx.service.oauth.WxMpOauthService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The formal OAuth binding representation remains a direct business response. */
class WxBindingRepresentationTest {
    private final WxMpOauthService oauth = mock(WxMpOauthService.class);
    private final ObjectMapper json = new JacksonConfig().objectMapper(new Jackson2ObjectMapperBuilder());
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new WxBindController(oauth))
            .setMessageConverters(new MappingJackson2HttpMessageConverter(json)).build();

    @AfterEach void clearUser() {
        UserContext.clear();
    }

    @Test void oauthUrlIsNotWrapped() throws Exception {
        UserContext.setUserId(42L);
        when(oauth.buildBindOauthUrl(42L)).thenReturn("https://test.invalid/oauth");
        var response = mvc.perform(get("/v1/wx/bind/oauth-url")).andExpect(status().isOk())
                .andReturn().getResponse();
        assertEquals(json.readTree("{\"url\":\"https://test.invalid/oauth\"}"),
                json.readTree(response.getContentAsByteArray()));
    }
}
