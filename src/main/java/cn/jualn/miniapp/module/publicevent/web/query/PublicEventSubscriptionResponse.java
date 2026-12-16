package cn.jualn.miniapp.module.publicevent.web.query;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record PublicEventSubscriptionResponse(boolean subscribed, OffsetDateTime subscribedAt) {
}
