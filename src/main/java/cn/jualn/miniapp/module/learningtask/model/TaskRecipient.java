package cn.jualn.miniapp.module.learningtask.model;

public record TaskRecipient(AssignmentSubject subject, Long deliveryUserId, String bindingId, String availability) {
}
