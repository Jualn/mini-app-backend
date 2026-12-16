package cn.jualn.miniapp.module.wx.web.callback;

/**
 * 微信事件处理器接口。
 */
public interface WxEventHandler {

    /**
     * 处理微信事件。
     *
     * @param event 微信事件消息
     */
    void handle(WxBaseMessage event);
}
