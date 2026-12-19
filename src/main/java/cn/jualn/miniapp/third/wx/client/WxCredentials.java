package cn.jualn.miniapp.third.wx.client;

import cn.jualn.miniapp.common.constant.RedisKeyConstant;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.third.wx.config.WxProperties;
import cn.jualn.miniapp.third.wx.dto.credential.MiniAccessTokenResponse;
import cn.jualn.miniapp.third.wx.dto.credential.MpAccessTokenResponse;
import cn.jualn.miniapp.third.wx.dto.credential.MpJsApiTicketResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;
import org.springframework.web.reactive.function.client.WebClient;
import java.net.URI;
import java.time.Duration;
import java.util.function.Supplier;

import static cn.jualn.miniapp.third.wx.client.WxProtocol.assertWxSuccess;
import static cn.jualn.miniapp.third.wx.client.WxProtocol.wxUri;

/** 每个微信客户端独享凭证刷新锁，通知发送与凭证读取共享调用时限。 */
@Slf4j
@RequiredArgsConstructor
final class WxCredentials {
    private static final String ACCESS_TOKEN_URL = "https://api.weixin.qq.com/cgi-bin/token";
    private static final String MP_JSAPI_TICKET_URL = "https://api.weixin.qq.com/cgi-bin/ticket/getticket";

    private final WebClient webClient;
    private final WxProperties wxProperties;
    private final RedisService redisService;
    private final Supplier<Duration> remainingBudget;
    private final java.util.concurrent.locks.ReentrantLock mpTokenMonitor = new java.util.concurrent.locks.ReentrantLock();
    private final Object miniTokenMonitor = new Object();
    private final Object jsTicketMonitor = new Object();

    /**
     * 获取服务号 access_token。
     * token 会缓存到 Redis，避免高频请求触发微信限流。
     *
     * @param forceRefresh 是否强制跳过缓存并重新向微信请求 token
     * @return 可用于服务号接口调用的 access_token
     * @throws ContractProblemException 当微信接口返回失败或响应为空时抛出
     */
    String getMpAccessToken(boolean forceRefresh) {
        String cacheKey = RedisKeyConstant.wxAccessToken("mp", wxProperties.getMp().getAppId());
        if (!forceRefresh) {
            String cachedToken = redisService.getString(cacheKey);
            if (StringUtils.hasText(cachedToken)) {
                return cachedToken;
            }
        }
        lockMpToken();
        try {
            if (!forceRefresh) {
                String cachedToken = redisService.getString(cacheKey);
                if (StringUtils.hasText(cachedToken)) return cachedToken;
            }
            return fetchMpAccessToken(cacheKey);
        } finally { mpTokenMonitor.unlock(); }
    }

    private String fetchMpAccessToken(String cacheKey) {
        URI url = wxUri(ACCESS_TOKEN_URL, "grant_type", "client_credential",
                "appid", wxProperties.getMp().getAppId(), "secret", wxProperties.getMp().getAppSecret());
        MpAccessTokenResponse response = webClient.get()
                .uri(url)
                .retrieve()
                .bodyToMono(MpAccessTokenResponse.class)
                .block(remainingBudget.get());
        MpAccessTokenResponse valid = assertWxSuccess(response, "服务号 access_token 获取失败");
        validateCredential(valid.getAccessToken(), valid.getExpiresIn(), "服务号 access_token");
        redisService.set(cacheKey, valid.getAccessToken(), credentialTtl(valid.getExpiresIn()));
        return valid.getAccessToken();
    }

    /**
     * 获取小程序 access_token。
     * token 会缓存到 Redis，避免高频请求触发微信限流。
     *
     * @param forceRefresh 是否强制跳过缓存并重新向微信请求 token
     * @return 可用于小程序接口调用的 access_token
     * @throws ContractProblemException 当微信接口返回失败或响应为空时抛出
     */
    String getMiniAccessToken(boolean forceRefresh) {
        String cacheKey = RedisKeyConstant.wxAccessToken("ma", wxProperties.getMa().getAppId());
        if (!forceRefresh) {
            String cachedToken = redisService.getString(cacheKey);
            if (StringUtils.hasText(cachedToken)) {
                return cachedToken;
            }
        }
        synchronized (miniTokenMonitor) {
            if (!forceRefresh) {
                String cachedToken = redisService.getString(cacheKey);
                if (StringUtils.hasText(cachedToken)) return cachedToken;
            }
            return fetchMiniAccessToken(cacheKey);
        }
    }

    private String fetchMiniAccessToken(String cacheKey) {
        URI url = wxUri(ACCESS_TOKEN_URL, "grant_type", "client_credential",
                "appid", wxProperties.getMa().getAppId(), "secret", wxProperties.getMa().getAppSecret());
        MiniAccessTokenResponse response = webClient.get()
                .uri(url)
                .retrieve()
                .bodyToMono(MiniAccessTokenResponse.class)
                .block();
        MiniAccessTokenResponse valid = assertWxSuccess(response, "小程序 access_token 获取失败");
        validateCredential(valid.getAccessToken(), valid.getExpiresIn(), "小程序 access_token");
        redisService.set(cacheKey, valid.getAccessToken(), credentialTtl(valid.getExpiresIn()));
        return valid.getAccessToken();
    }

    /**
     * 获取服务号 JS-SDK jsapi_ticket。
     * <p>
     * ticket 需要配合当前页面 URL 生成 wx.config 签名。
     * </p>
     *
     * @param forceRefresh 是否强制刷新
     * @return jsapi_ticket
     */
    String getMpJsApiTicket(boolean forceRefresh) {
        String cacheKey = RedisKeyConstant.wxJsApiTicket(wxProperties.getMp().getAppId());
        if (!forceRefresh) {
            String cachedTicket = redisService.getString(cacheKey);
            if (StringUtils.hasText(cachedTicket)) {
                return cachedTicket;
            }
        }
        synchronized (jsTicketMonitor) {
            if (!forceRefresh) {
                String cachedTicket = redisService.getString(cacheKey);
                if (StringUtils.hasText(cachedTicket)) return cachedTicket;
            }
            String token = getMpAccessToken(false);
            MpJsApiTicketResponse response = callGetJsApiTicket(token);
            if (response != null && response.isTokenExpired()) {
                log.warn("微信服务号 access_token 失效，刷新后重试获取 jsapi_ticket");
                token = refreshMpAccessToken(token);
                response = callGetJsApiTicket(token);
            }
            MpJsApiTicketResponse valid = assertWxSuccess(response, "获取服务号 jsapi_ticket 失败");
            validateCredential(valid.getTicket(), valid.getExpiresIn(), "服务号 jsapi_ticket");
            redisService.set(cacheKey, valid.getTicket(), credentialTtl(valid.getExpiresIn()));
            return valid.getTicket();
        }
    }

    /**
     * 调用微信获取 jsapi_ticket 接口。
     */
    private MpJsApiTicketResponse callGetJsApiTicket(String token) {
        URI url = wxUri(MP_JSAPI_TICKET_URL, "access_token", token, "type", "jsapi");

        return webClient.get()
                .uri(url)
                .retrieve()
                .bodyToMono(MpJsApiTicketResponse.class)
                .block();
    }

    String refreshMpAccessToken(String staleToken) {
        String cacheKey = RedisKeyConstant.wxAccessToken("mp", wxProperties.getMp().getAppId());
        lockMpToken();
        try {
            String current = redisService.getString(cacheKey);
            if (StringUtils.hasText(current) && !current.equals(staleToken)) return current;
            return fetchMpAccessToken(cacheKey);
        } finally { mpTokenMonitor.unlock(); }
    }

    private void lockMpToken() {
        try {
            if (!mpTokenMonitor.tryLock(remainingBudget.get().toNanos(), java.util.concurrent.TimeUnit.NANOSECONDS))
                throw new IllegalStateException("wechat token lock budget exhausted");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("wechat token lock interrupted");
        }
    }

    String refreshMiniAccessToken(String staleToken) {
        String cacheKey = RedisKeyConstant.wxAccessToken("ma", wxProperties.getMa().getAppId());
        synchronized (miniTokenMonitor) {
            String current = redisService.getString(cacheKey);
            if (StringUtils.hasText(current) && !current.equals(staleToken)) return current;
            return fetchMiniAccessToken(cacheKey);
        }
    }

    private void validateCredential(String value, Integer expiresIn, String credentialName) {
        if (!StringUtils.hasText(value) || expiresIn == null || expiresIn <= 200) {
            throw ContractProblemException.externalServiceUnavailable(credentialName + " 返回内容无效");
        }
    }

    private Duration credentialTtl(Integer expiresIn) {
        return Duration.ofSeconds(expiresIn - 200L);
    }

}
