package cn.jualn.miniapp.module.learningtask.service.notification;

import cn.jualn.miniapp.module.learningtask.model.AssignmentSubject;
import java.time.LocalDateTime;

/**
 * Frozen, non-sensitive business event. Adapter must durably accept in the caller's DB transaction.
 */
public record TaskNotice(String occurrence, String type, long taskId, long assignmentId, Long userId,
                     String title, LocalDateTime beforeDeadline, LocalDateTime afterDeadline,
                     LocalDateTime supplementDeadline, AssignmentSubject subject, String bindingId, String availability) {
    public TaskNotice(String occurrence, String type, long taskId, long assignmentId, long userId, String title, LocalDateTime beforeDeadline, LocalDateTime afterDeadline, LocalDateTime supplementDeadline, AssignmentSubject subject, String bindingId) {
        this(occurrence, type, taskId, assignmentId, userId, title, beforeDeadline, afterDeadline, supplementDeadline, subject, bindingId, "AVAILABLE");
    }
}
