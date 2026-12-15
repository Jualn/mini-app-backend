package cn.jualn.miniapp.module.notify.api;

import java.util.Map;

/** Owner implementation must leave unrelated notification types eligible. */
public interface NotificationDeliveryEligibility {
    boolean isEligible(NotificationDeliveryContext notification, Map<String,Object> frozen);
}
