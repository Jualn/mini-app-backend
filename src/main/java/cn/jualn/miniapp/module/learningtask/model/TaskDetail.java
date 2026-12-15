package cn.jualn.miniapp.module.learningtask.model;

import cn.jualn.miniapp.module.authorization.model.UnifiedModels;
import java.time.LocalDateTime;
import java.util.List;

public record TaskDetail(long taskId, String title, String description, Long articleId, TaskStatus status,
                   TaskRequirements requirements, boolean reviewRequired, LocalDateTime firstDeadline,
                   long deadlineRevision, TaskAudience audience, long revision, long createdBy,
                   LocalDateTime createdAt, LocalDateTime updatedAt, LocalDateTime publishedAt,
                   LocalDateTime closedAt, LocalDateTime cancelledAt, Long cancelledBy, String cancellationReason,
                   String articleAvailability,
                   UnifiedModels.Target managementTarget, Long configurationVersion, Boolean allowSupplement, CreditSelection credit, Long replacesTaskId, List<Long> carriedAssignmentIds) {
    public TaskDetail(long taskId, String title, String description, Long articleId, TaskStatus status, TaskRequirements requirements,
                boolean reviewRequired, LocalDateTime firstDeadline, long deadlineRevision, TaskAudience audience,
                long revision, long createdBy, LocalDateTime createdAt, LocalDateTime updatedAt,
                LocalDateTime publishedAt, LocalDateTime closedAt, LocalDateTime cancelledAt, Long cancelledBy,
                String cancellationReason, String articleAvailability, UnifiedModels.Target managementTarget) {
        this(taskId, title, description, articleId, status, requirements, reviewRequired, firstDeadline,
                deadlineRevision, audience, revision, createdBy, createdAt, updatedAt, publishedAt, closedAt,
                cancelledAt, cancelledBy, cancellationReason, articleAvailability, managementTarget, 1L, true, null, null, null);
    }
}
