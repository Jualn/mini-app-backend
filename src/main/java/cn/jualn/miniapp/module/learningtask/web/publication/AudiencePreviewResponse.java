package cn.jualn.miniapp.module.learningtask.web.publication;

public record AudiencePreviewResponse(String previewId, String taskId, String purpose, int resolvedCount, int newAssignmentCount,
                      int alreadyAssignedCount, String expiresAt, String createdAt, boolean canApply,
                      int blockedCount, int restoringAssignmentCount) {
}
