package cn.jualn.miniapp.module.user.listener;

import cn.jualn.miniapp.module.user.event.UserProfileUpdatedEvent;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** Absorb historical profile events without reserving a second audit after validation. */
@Component
public class UserProfileAuditListener {
    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void onUserProfileUpdated(UserProfileUpdatedEvent event) {
        // No side effects: profiles become effective only after synchronous checks.
    }
}
