package cn.jualn.miniapp.module.learningtask.service.publication;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalDateTime;

public record ApplyPreviewCommand(long previewId, String reason,
                    @JsonInclude(JsonInclude.Include.NON_NULL) LocalDateTime newAssignmentDeadline,
                    @JsonInclude(JsonInclude.Include.NON_NULL) Boolean restoreUnstartedRevoked) {
    public ApplyPreviewCommand(long previewId, String reason) { this(previewId, reason, null, null); }
}
