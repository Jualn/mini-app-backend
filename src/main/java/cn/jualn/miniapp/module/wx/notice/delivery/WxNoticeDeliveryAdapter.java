package cn.jualn.miniapp.module.wx.notice.delivery;

import cn.jualn.miniapp.module.notify.model.NotifyType;
import cn.jualn.miniapp.module.wx.notice.WxDeliveryTemplateSnapshot;
import cn.jualn.miniapp.third.wx.notice.WxNoticeSendResult;

import java.util.Map;

/**
 * Application channel boundary; no provider response DTO or error-code interpretation leaks to Delivery.
 */
public interface WxNoticeDeliveryAdapter {
    String channel();

    boolean isChannelEnabled();

    boolean isDeliveryAvailable(NotifyType type);

    WxDeliveryTemplateSnapshot prepare(NotifyType type, Map<String, Object> frozen);

    boolean isFrozenAvailable(WxDeliveryTemplateSnapshot snapshot, NotifyType type);

    WxNoticeSendResult deliver(Long userId, WxDeliveryTemplateSnapshot snapshot, String notificationId, Runnable beforeProviderCall);
}
