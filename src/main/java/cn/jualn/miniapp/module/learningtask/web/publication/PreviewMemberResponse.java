package cn.jualn.miniapp.module.learningtask.web.publication;

import cn.jualn.miniapp.module.learningtask.model.AssignmentSubject;
import cn.jualn.miniapp.module.learningtask.service.audience.LearningTaskRecipientOptions;
import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record PreviewMemberResponse(AssignmentSubject subject,
                             String availability, String deliveryUserId, String bindingId,
                             boolean alreadyAssigned, LearningTaskRecipientOptions.Display recipientDisplay) {
}
