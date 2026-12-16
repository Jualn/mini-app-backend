package cn.jualn.miniapp.module.content.service.notification;

import cn.jualn.miniapp.module.content.service.target.GrowthManagementTargets;
import cn.jualn.miniapp.module.notify.api.NotificationContentAccess;
import cn.jualn.miniapp.module.notify.api.NotificationDeliveryContext;
import cn.jualn.miniapp.module.notify.api.NotificationDeliveryEligibility;
import cn.jualn.miniapp.module.post.service.growth.GrowthRecordAccess;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class GrowthNotificationAccess implements NotificationContentAccess, NotificationDeliveryEligibility {
    private final GrowthManagementTargets targets;
    private final GrowthRecordAccess records;

    @Override
    public Decision evaluate(long recipient, Integer type, Long id) {
        if (id == null || type == null || type != 1 && type != 4) {
            return new Decision(false, true, null);
        }
        Long post = targets.root(type == 1 ? "post" : "comment", id);
        return post == null ? new Decision(false, true, null)
                : new Decision(true, records.mayRead(post, recipient, true), post.toString());
    }

    @Override
    public boolean isEligible(NotificationDeliveryContext notification, Map<String, Object> frozen) {
        return evaluate(notification.userId(), notification.targetType(), notification.targetId()).allowed();
    }
}
