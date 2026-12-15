package cn.jualn.miniapp.module.notify.async;

import cn.jualn.miniapp.infrastructure.async.job.JobHandler;
import cn.jualn.miniapp.module.notify.service.delivery.NotificationDispatch;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class NotificationDeliveryJobHandler implements JobHandler<NotificationDeliveryJobPayload> {
    private final NotificationDispatch dispatch;

    @Override
    public String jobType() {
        return "notification.wechat-deliver";
    }

    @Override
    public int schemaVersion() {
        return 2;
    }

    @Override
    public Class<NotificationDeliveryJobPayload> payloadType() {
        return NotificationDeliveryJobPayload.class;
    }

    @Override
    public void handle(NotificationDeliveryJobPayload payload) {
        dispatch.execute(payload.deliveryId());
    }

    @Override
    public void handle(NotificationDeliveryJobPayload payload,
                       cn.jualn.miniapp.infrastructure.async.job.JobExecutionContext context) {
        dispatch.execute(payload.deliveryId(), context);
    }
}
