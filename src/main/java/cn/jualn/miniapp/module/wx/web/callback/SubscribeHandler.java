package cn.jualn.miniapp.module.wx.web.callback;

import cn.jualn.miniapp.module.wx.service.binding.WxFollowEvents;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 微信 subscribe 事件处理器。
 */
@Slf4j
@Component("mp:event:subscribe")
@RequiredArgsConstructor
class SubscribeHandler implements WxEventHandler {

    private final WxFollowEvents followEvents;

    /**
     * 处理用户关注事件。
     *
     * @param event 微信事件消息
     */
    @Override
    public void handle(WxBaseMessage event) {
        log.debug("处理微信 subscribe 事件");
        followEvents.onSubscribe(event.getEventKey(), event.getFromUserName());
    }
}
