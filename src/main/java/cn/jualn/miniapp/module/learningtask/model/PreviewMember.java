package cn.jualn.miniapp.module.learningtask.model;

import com.fasterxml.jackson.annotation.JsonInclude;

public record PreviewMember(AssignmentSubject subject, String availability, Long deliveryUserId, String bindingId,
                            boolean alreadyAssigned,
                            @JsonInclude(JsonInclude.Include.NON_NULL) Long restoringAssignmentId) {
    public PreviewMember(AssignmentSubject subject, String availability, Long deliveryUserId, String bindingId, boolean alreadyAssigned) {
        this(subject, availability, deliveryUserId, bindingId, alreadyAssigned, null);
    }

    public TaskRecipient recipient() {
        return new TaskRecipient(subject, deliveryUserId, bindingId, availability);
    }
}
