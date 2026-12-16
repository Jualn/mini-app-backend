package cn.jualn.miniapp.module.home.web;

import cn.jualn.miniapp.common.constant.UserContext;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.exception.GlobalExceptionHandler;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.home.mapper.HomeBannerMapper;
import cn.jualn.miniapp.module.home.model.BannerTarget.Type;
import cn.jualn.miniapp.module.home.service.banner.HomeBannerService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class HomeBannerBoundaryTest {
    private static final String CURRENT = "\"home-banners-1-v3\"";
    private final HomeBannerMapper banners = mock(HomeBannerMapper.class);
    private final CurrentAuthorization authorization = mock(CurrentAuthorization.class);
    private final HomeBannerService service = new HomeBannerService(banners, authorization, null, null, null);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new HomeController(service, null))
            .setControllerAdvice(new GlobalExceptionHandler()).build();

    @AfterEach
    void clearActor() {
        UserContext.clear();
    }

    @Test
    void authorizationAndRevisionPrecedeStrictBodyValidation() throws Exception {
        UserContext.setUserId(7L);
        String invalid = "{\"items\":[{\"enabled\":\"true\"}]}";
        doThrow(ContractProblemException.forbidden("Denied")).doNothing().when(authorization)
                .requirePublishedPlatformDuty(7, "HOME_BANNER_MANAGE", "HOME", "home-banner:manage");
        mvc.perform(put(HomeController.BANNERS).contentType("application/json").content(invalid))
                .andExpect(status().isForbidden());
        verifyNoInteractions(banners);
        when(banners.lockRevision()).thenReturn(3L);
        mvc.perform(put(HomeController.BANNERS).contentType("application/json").content(invalid))
                .andExpect(status().is(428));
        mvc.perform(put(HomeController.BANNERS).header("If-Match", "\"stale\"")
                        .contentType("application/json").content(invalid))
                .andExpect(status().isPreconditionFailed());
        mvc.perform(put(HomeController.BANNERS).header("If-Match", CURRENT)
                        .contentType("application/json").content(invalid))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].code").value("INVALID_VALUE"));
        verify(banners, never()).items();
    }

    @Test
    void explicitJsonNullStillWaitsForTheVersionCheck() throws Exception {
        UserContext.setUserId(7L);
        when(banners.lockRevision()).thenReturn(3L);
        mvc.perform(put(HomeController.BANNERS).contentType(MediaType.APPLICATION_JSON).content("null"))
                .andExpect(status().is(428));
        mvc.perform(put(HomeController.BANNERS).header("If-Match", CURRENT)
                        .contentType(MediaType.APPLICATION_JSON).content("null"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].code").value("INVALID_VALUE"));
        verify(banners, never()).items();
    }

    @Test
    void unchangedOrderAndAbsentOptionalValuesDoNotAdvanceRevision() throws Exception {
        UserContext.setUserId(7L);
        when(banners.lockRevision()).thenReturn(3L);
        when(banners.items()).thenReturn(List.of(new HomeBannerMapper.Row(Type.ARTICLE, 15L, true, null, null)));
        String body = """
                {"items":[{"enabled":true,"target":{"targetType":"ARTICLE","targetId":"15"}}]}
                """;
        mvc.perform(put(HomeController.BANNERS).header("If-Match", CURRENT)
                        .contentType(MediaType.APPLICATION_JSON).accept(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(header().string("ETag", CURRENT))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.items[0].target.targetId").value("15"))
                .andExpect(jsonPath("$.items[0].titleOverride").doesNotExist());
        verify(banners, never()).clear();
        verify(banners, never()).advanceRevision();
        mvc.perform(put(HomeController.BANNERS).header("If-Match", CURRENT).contentType("application/json")
                        .content(body.replace("\"enabled\":true", "\"enabled\":true,\"titleOverride\":null")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].code").value("INVALID_VALUE"));
        verify(banners, times(1)).items();
    }
}
