package cn.jualn.miniapp.third.wx.service;

import cn.jualn.miniapp.common.constant.RedisKeyConstant;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.user.service.identity.OfficialAccountIdentity;
import cn.jualn.miniapp.module.wx.service.binding.WxBindService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WxBindServiceTest {

    @Mock
    private RedisService redisService;

    @Mock
    private OfficialAccountIdentity userService;

    @Test
    void handleScanBind_shouldUpdateMpOpenidWhenSceneAndUserExist() {
        WxBindService wxBindService = new WxBindService(redisService, userService);
        String scene = "bind_42_a1b2c3d4";
        when(redisService.getString(RedisKeyConstant.wxBindScene(scene))).thenReturn("42");
        wxBindService.handleScanBind(scene, "mp_openid_1", "scan");

        verify(userService).bindOfficialAccountIdentity(42L, "mp_openid_1");
        verify(redisService).delete(RedisKeyConstant.wxBindScene(scene));
    }

    @Test
    void handleScanBind_shouldSkipWhenSceneMissing() {
        WxBindService wxBindService = new WxBindService(redisService, userService);
        when(redisService.getString(anyString())).thenReturn(null);

        wxBindService.handleScanBind("bind_42_missing", "mp_openid_1", "scan");

        verifyNoInteractions(userService);
        verify(redisService).getString(RedisKeyConstant.wxBindScene("bind_42_missing"));
    }
}
