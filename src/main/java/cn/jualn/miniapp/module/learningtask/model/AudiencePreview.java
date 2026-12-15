package cn.jualn.miniapp.module.learningtask.model;

import java.time.LocalDateTime;
import java.util.List;

public record AudiencePreview(long previewId, long taskId, PublicationPurpose purpose, List<PreviewMember> members,
                              int newAssignmentCount, int alreadyAssignedCount, LocalDateTime createdAt,
                              LocalDateTime expiresAt, int blockedCount, boolean applicable) {
    public AudiencePreview {
        members = members == null ? List.of() : List.copyOf(members);
    }

    public AudiencePreview(long previewId, long taskId, PublicationPurpose purpose, List<PreviewMember> members, int newAssignmentCount, int alreadyAssignedCount, LocalDateTime createdAt, LocalDateTime expiresAt, int blockedCount) {
        this(previewId, taskId, purpose, members, newAssignmentCount, alreadyAssignedCount, createdAt, expiresAt, blockedCount, true);
    }

    public boolean canApply() {
        return applicable && blockedCount == 0 && (newAssignmentCount > 0 || restoringAssignmentCount() > 0);
    }

    public int restoringAssignmentCount() {
        return (int) members.stream().filter(m -> m.restoringAssignmentId() != null && "AVAILABLE".equals(m.availability())).count();
    }
}
