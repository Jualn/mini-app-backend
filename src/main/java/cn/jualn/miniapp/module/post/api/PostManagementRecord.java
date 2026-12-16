package cn.jualn.miniapp.module.post.api;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.time.PlatformTime;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;

/** Management history for community content. Owners retain their own rows and access checks. */
public record PostManagementRecord(Long id, Long operatorId, String action, String reason, Long revision,
        @JsonIgnore LocalDateTime createdAt) {
    /** Both post and comment takedowns must round-trip the actual reason in managementHistory. */
    public static void requireTakeDownReason(String reason) {
        if (reason == null || reason.isBlank()) {
            throw ContractProblemException.conflict("conflict", "操作原因不能为空");
        }
        if (reason.codePointCount(0, reason.length()) > 255) {
            throw ContractProblemException.conflict("conflict", "下架原因不能超过255个字符");
        }
    }

    @JsonProperty("occurredAt")
    public OffsetDateTime occurredAt() {
        return PlatformTime.toApi(createdAt);
    }
}
