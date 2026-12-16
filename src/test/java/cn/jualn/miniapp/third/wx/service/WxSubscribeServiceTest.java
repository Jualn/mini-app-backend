package cn.jualn.miniapp.third.wx.service;

import cn.jualn.miniapp.module.wx.service.binding.WxBindService;
import cn.jualn.miniapp.module.wx.service.binding.WxFollowEvents;
import cn.jualn.miniapp.module.wx.web.callback.WxBaseMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class WxSubscribeServiceTest {

    @Mock
    private WxBindService wxBindService;

    private WxFollowEvents wxSubscribeService;

    @BeforeEach
    void setUp() {
        wxSubscribeService = new WxFollowEvents(wxBindService);
    }

    @Test
    void onSubscribe_shouldUseSceneWhenQrSceneEventKey() {
        WxBaseMessage event = WxBaseMessage.builder()
                .fromUserName("mp_openid_1")
                .eventKey("qrscene_bind_10_a1b2c3d4")
                .build();

        wxSubscribeService.onSubscribe(event.getEventKey(), event.getFromUserName());

        verify(wxBindService).handleScanBind("bind_10_a1b2c3d4", "mp_openid_1", "subscribe");
        verify(wxBindService, never()).handleDirectSubscribe("mp_openid_1");
    }

    @Test
    void onSubscribe_shouldHandleDirectSubscribeWhenNoEventKey() {
        WxBaseMessage event = WxBaseMessage.builder()
                .fromUserName("mp_openid_2")
                .eventKey(null)
                .build();

        wxSubscribeService.onSubscribe(event.getEventKey(), event.getFromUserName());

        verify(wxBindService).handleDirectSubscribe("mp_openid_2");
    }

    @Test
    void onScan_shouldUseOriginalScene() {
        WxBaseMessage event = WxBaseMessage.builder()
                .fromUserName("mp_openid_3")
                .eventKey("bind_20_xx00yy11")
                .build();

        wxSubscribeService.onScan(event.getEventKey(), event.getFromUserName());

        verify(wxBindService).handleScanBind("bind_20_xx00yy11", "mp_openid_3", "scan");
    }
}

