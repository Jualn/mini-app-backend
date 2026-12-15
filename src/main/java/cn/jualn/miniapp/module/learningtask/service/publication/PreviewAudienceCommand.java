package cn.jualn.miniapp.module.learningtask.service.publication;

import cn.jualn.miniapp.module.learningtask.model.PublicationPurpose;
import cn.jualn.miniapp.module.learningtask.model.TaskAudience;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalDateTime;

public record PreviewAudienceCommand(PublicationPurpose purpose, TaskAudience audience,
                             @JsonInclude(JsonInclude.Include.NON_NULL) LocalDateTime newAssignmentDeadline,
                             @JsonInclude(JsonInclude.Include.NON_NULL) Boolean restoreUnstartedRevoked) {
    public PreviewAudienceCommand(PublicationPurpose purpose, TaskAudience audience) { this(purpose, audience, null, null); }
}
