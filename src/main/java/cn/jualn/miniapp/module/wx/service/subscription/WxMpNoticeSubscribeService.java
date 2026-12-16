package cn.jualn.miniapp.module.wx.service.subscription;

import cn.jualn.miniapp.common.constant.RedisKeyConstant;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 服务号通知订阅入口结果服务。
 * <p>
 * 只记录用户完成过订阅入口操作，不把它作为后续发送成功的强依据。
 * 既有服务号投递由微信权威校验订阅资格，结果由 Delivery 持久化；本服务不伪造授权次数。
 * </p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WxMpNoticeSubscribeService {

    private final RedisService redisService;

    /**
     * 记录 H5 订阅入口结果。
     */
    public void recordResult(String state, Boolean success) {
        if (!StringUtils.hasText(state)) {
            throw ContractProblemException.conflict("conflict", "订阅结果参数不完整");
        }

        String userIdRaw = redisService.getAndDeleteString(RedisKeyConstant.wxMpSubscribeState(state));
        if (!StringUtils.hasText(userIdRaw)) {
            throw ContractProblemException.gone("订阅状态已过期，请重新开启");
        }

        Long userId = Long.valueOf(userIdRaw);

        if (Boolean.TRUE.equals(success)) {
            log.debug("服务号通知订阅入口完成，userId={}", userId);

            return;
        }

        log.debug("服务号通知订阅入口未完成，userId={}", userId);
    }
}
