package cn.jualn.miniapp.module.learningtask.service.notification;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.notify.api.NotificationDeliveryContext;
import cn.jualn.miniapp.module.notify.model.NotifyType;
import cn.jualn.miniapp.module.notify.model.NotificationCategory;
import cn.jualn.miniapp.module.notify.api.NotificationDeliveryEligibility;
import cn.jualn.miniapp.module.person.service.access.PersonBusinessScopes;
import cn.jualn.miniapp.module.user.service.account.UserCurrentLoginAccess;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Business-owned revalidation at each external send; never grants access from a frozen identity. */
@Service @RequiredArgsConstructor
public class LearningTaskNotificationEligibility implements NotificationDeliveryEligibility {
    private final PersonBusinessScopes persons;
    private final UserCurrentLoginAccess accounts;
    @Transactional
    public boolean isEligible(NotificationDeliveryContext notification,Map<String,Object> frozen){
        if(NotificationCategory.of(NotifyType.fromCode(notification.type()))!=NotificationCategory.LEARNING_TASK)return true;
        String person=frozen.get("recipientPersonId")==null?null:frozen.get("recipientPersonId").toString();
        String binding=frozen.get("recipientBindingId")==null?null:frozen.get("recipientBindingId").toString();
        if(person!=null){
            persons.lock(false);
            var current=persons.deliveryBinding(person);
            if(current!=null && "VERIFICATION_REQUIRED".equals(current.status()))throw new IllegalStateException("Recipient binding unverified");
            if(current==null || !"ACTIVE".equals(current.status()) || !Objects.equals(current.userId(),notification.userId())
                    || binding==null || !binding.equals(current.bindingId()))return false;
        }
        try {accounts.require(notification.userId());return true;}
        catch (ContractProblemException unavailable){
            if(unavailable.getStatus()==HttpStatus.FORBIDDEN||unavailable.getStatus()==HttpStatus.NOT_FOUND)return false;
            throw unavailable;
        }
    }
}
