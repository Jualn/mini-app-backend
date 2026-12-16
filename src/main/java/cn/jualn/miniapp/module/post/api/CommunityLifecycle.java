package cn.jualn.miniapp.module.post.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;

/** Current community publication facts shared by owner and management reads. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record CommunityLifecycle(
        OffsetDateTime acceptedAt,
        String submissionVersion,
        @JsonInclude(JsonInclude.Include.ALWAYS) String effectiveVersion,
        String visibility,
        String safety,
        boolean authorDeleted,
        boolean adminHidden,
        OffsetDateTime temporaryVisibleUntil) {}
