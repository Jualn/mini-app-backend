package cn.jualn.miniapp.module.notify.async;

import cn.jualn.miniapp.infrastructure.async.job.JobExecutionContext;
import cn.jualn.miniapp.infrastructure.async.job.JobHandler;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Consume schema 1 without synthesizing a new event. Its only output type was
 * ACTIVITY_REMIND (4), which has no V1 category and is skipped before any receipt
 * or delivery write. Neither the free-form event key nor its text proves a current
 * reminder, cancellation, or recipient scope.
 */
@Component
@RequiredArgsConstructor
public class ActivityBusinessNotificationJobHandler
        implements JobHandler<ActivityBusinessNotificationJobPayload> {
    private final TransactionTemplate transactionTemplate;

    @Override public String jobType() { return "activity.business-notification.fanout"; }
    @Override public int schemaVersion() { return 1; }
    @Override public Class<ActivityBusinessNotificationJobPayload> payloadType() {
        return ActivityBusinessNotificationJobPayload.class;
    }
    @Override public void handle(ActivityBusinessNotificationJobPayload payload) {
        handle(payload, null);
    }
    @Override public void handle(ActivityBusinessNotificationJobPayload payload, JobExecutionContext context) {
        Objects.requireNonNull(payload, "Activity notification payload required");
        if (context == null) return; // Registry compatibility entry, not a durable worker.
        context.prepareBatch();
        transactionTemplate.executeWithoutResult(status -> context.requireOwnership());
        // JobWorker records completion with its normal ownership CAS. No subscriber scan or replay.
    }
}
