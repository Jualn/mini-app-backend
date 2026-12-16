package cn.jualn.miniapp.module.post.api;

import cn.jualn.miniapp.common.time.PlatformTime;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;

/** Management history for community content. Owners retain their own rows and access checks. */
public record PostManagementRecord(Long id, Long operatorId, String action, String reason, Long revision,
        @JsonIgnore LocalDateTime createdAt) {
    @JsonProperty("occurredAt")
    public OffsetDateTime occurredAt() {
        return PlatformTime.toApi(createdAt);
    }
}
