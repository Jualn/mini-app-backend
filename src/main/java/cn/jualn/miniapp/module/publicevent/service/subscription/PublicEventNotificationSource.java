package cn.jualn.miniapp.module.publicevent.service.subscription;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.module.notify.api.NotificationSource;
import cn.jualn.miniapp.module.notify.api.ReminderPlanView;
import cn.jualn.miniapp.module.notify.model.NotifyType;
import cn.jualn.miniapp.module.notify.payload.NotifyPayload;
import cn.jualn.miniapp.module.notify.service.reminder.ReminderOccurrence;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class PublicEventNotificationSource implements NotificationSource {
    private final PublicEventSubscriptionService subscriptions;
    public int sourceType() { return 2; }
    public TargetType targetType() { return TargetType.EXAM; }
    public long upperBound(long id,String scope) {
        if (!"SUBSCRIBERS".equals(scope)) throw new IllegalArgumentException("Unsupported PublicEvent scope");
        return subscriptions.subscriberUpperBound(id);
    }
    public List<Long> recipients(long id,String scope,long after,long upper,int limit) {
        if (scope!=null && !"SUBSCRIBERS".equals(scope)) throw new IllegalArgumentException("Unsupported PublicEvent scope");
        return subscriptions.listSubscriberUserIds(id,after,upper,limit);
    }
    public NotifyPayload reminder(long user,ReminderPlanView plan) {
        return NotifyPayload.builder().receiverId(user).type(NotifyType.fromCode(plan.getNotifyType()))
            .title(plan.getTitle()).content(plan.getContent()).targetType(targetType()).targetId(plan.getSourceId())
            .sourceKey(ReminderOccurrence.sourceKey(plan,user)).reminderPlanId(plan.getId())
            .businessTime(plan.getSubjectStartsAt()).businessLocation(plan.getSubjectLocation()).build();
    }
    public Map<String,Object> content(NotifyPayload payload) {
        String key=switch(payload.getType()) {
            case PUBLIC_EVENT_START_REMINDER -> "publicEventStartTime";
            case PUBLIC_EVENT_REGISTRATION_DEADLINE_REMINDER -> "registrationDeadlineTime";
            default -> null;
        };
        if(key==null || payload.getBusinessTime()==null) return Map.of();
        Map<String,Object> result=new LinkedHashMap<>();result.put(key,payload.getBusinessTime().toString());
        result.put("businessTime",payload.getBusinessTime().toString());
        if(payload.getBusinessLocation()!=null) result.put("location",payload.getBusinessLocation());
        return result;
    }
}
