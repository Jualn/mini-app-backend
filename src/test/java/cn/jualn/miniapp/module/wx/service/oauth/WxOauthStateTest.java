package cn.jualn.miniapp.module.wx.service.oauth;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WxOauthStateTest {
    @Test void readsAndWritesExistingRedisStringsForBothFlows() {
        assertEquals("bind:42", WxOauthState.binding(42L));
        assertEquals("subscribe", WxOauthState.SUBSCRIBE);
        assertFalse(WxOauthState.isResolved("bind:42"));

        String bind = "resolved-bind:42:b3BlbmlkLTE";
        String subscribe = "resolved-subscribe:b3BlbmlkLTE";
        assertEquals(bind, WxOauthState.resolve("bind:42", "openid-1"));
        assertEquals(subscribe, WxOauthState.resolve("subscribe", "openid-1"));
        assertTrue(WxOauthState.isResolved(bind));
        assertTrue(WxOauthState.isResolved(subscribe));
        assertEquals(42L, WxOauthState.identity(bind).bindingUserId());
        assertEquals("openid-1", WxOauthState.identity(bind).mpOpenid());
        assertNull(WxOauthState.identity(subscribe).bindingUserId());
        assertEquals("openid-1", WxOauthState.identity(subscribe).mpOpenid());

        String url = "https://test.invalid/h5/service-subscribe/index.html?mode=bind-success";
        assertEquals("done:" + url, WxOauthState.completed(url));
        assertTrue(WxOauthState.isComplete("done:" + url));
        assertEquals(url, WxOauthState.redirect("done:" + url));
    }

    @Test void invalidStateIsNotReinterpretedAsASubscription() {
        assertThrows(ContractProblemException.class, () -> WxOauthState.resolve("bind:not-id", "openid-1"));
        assertThrows(ContractProblemException.class, () -> WxOauthState.identity("resolved-bind::b3BlbmlkLTE"));
        assertThrows(ContractProblemException.class, () -> WxOauthState.identity("resolved-subscribe:!"));
        assertThrows(ContractProblemException.class, () -> WxOauthState.identity("unknown"));
    }
}
