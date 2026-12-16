package cn.jualn.miniapp.module.wx.service.binding;

import cn.jualn.miniapp.common.constant.RedisKeyConstant;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.user.service.identity.OfficialAccountIdentity;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 服务号关注事件及此前签发的扫码场景兼容。
 * 新绑定使用 OAuth；已签发的扫码场景仍可在原有效期内完成绑定。
 *
 * @implNote 绑定 scene 与 userId 的映射暂存于 Redis，用于回调时定位小程序用户。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WxBindService {

    private final RedisService redisService;
    private final OfficialAccountIdentity userService;

    /**
     * 处理扫码相关绑定回调（包括：扫码后关注 subscribe、已关注再扫码 scan）。
     *
     * @param scene     绑定场景值
     * @param mpOpenid  服务号侧用户 openid
     * @param eventType 微信事件类型（subscribe/scan）
     */
    public void handleScanBind(String scene, String mpOpenid, String eventType) {
        if (!StringUtils.hasText(scene) || !StringUtils.hasText(mpOpenid)) {
            log.warn("微信绑定回调参数不完整，eventType={}", eventType);
            return;
        }

        String userIdRaw = redisService.getString(buildSceneKey(scene));
        if (!StringUtils.hasText(userIdRaw)) {
            log.warn("微信绑定场景不存在或已过期，eventType={}", eventType);
            return;
        }

        Long userId;
        try {
            userId = Long.parseLong(userIdRaw);
        } catch (NumberFormatException ex) {
            log.error("微信绑定场景数据异常", ex);
            return;
        }

        userService.bindOfficialAccountIdentity(userId, mpOpenid);
        redisService.delete(buildSceneKey(scene));
        log.info("微信扫码绑定完成，userId={}, eventType={}", userId, eventType);
    }

    /**
     * 未扫码直接关注服务号。当前仅记录日志，后续可扩展欢迎消息、打标签等逻辑。
     *
     * @param mpOpenid 服务号侧用户 openid
     */
    public void handleDirectSubscribe(String mpOpenid) {
        log.info("微信服务号直接关注事件未携带 scene，跳过小程序绑定");
    }

    /**
     * 生成 scene 缓存键。
     *
     * @param scene 绑定场景值
     * @return Redis key
     */
    private String buildSceneKey(String scene) {
        return RedisKeyConstant.wxBindScene(scene);
    }
}
