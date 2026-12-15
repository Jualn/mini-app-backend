package cn.jualn.miniapp.module.notify.api;

import cn.jualn.miniapp.module.notify.model.NotificationSubscriptionScene;
import cn.jualn.miniapp.module.notify.model.NotifyType;
import java.util.List;

/** Business owners evaluate a prospective operation; no relationship or permission writes. */
public interface NotificationSubscriptionContext {
    boolean supports(NotificationSubscriptionScene scene);
    List<NotifyType> types(NotificationSubscriptionScene scene, long resourceId);
}
