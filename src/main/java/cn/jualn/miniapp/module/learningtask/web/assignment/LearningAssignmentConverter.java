package cn.jualn.miniapp.module.learningtask.web.assignment;

import cn.jualn.miniapp.config.TimeConfig;
import cn.jualn.miniapp.module.learningtask.model.AssignmentDetail;
import cn.jualn.miniapp.module.learningtask.service.assignment.LearningAssignmentQueries;
import cn.jualn.miniapp.module.learningtask.service.assignment.LearningAssignmentReads.AssignmentView;
import cn.jualn.miniapp.module.learningtask.service.audience.LearningTaskRecipientOptions;
import cn.jualn.miniapp.module.learningtask.web.draft.LearningTaskDraftConverter;
import java.time.LocalDateTime;
import org.springframework.stereotype.Component;

@Component
public class LearningAssignmentConverter {
    private final LearningTaskDraftConverter drafts;

    public LearningAssignmentConverter(LearningTaskDraftConverter drafts) {
        this.drafts = drafts;
    }

    public MyAssignmentPageResponse mine(LearningAssignmentQueries.MyAssignments page) {
        return new MyAssignmentPageResponse(page.items().stream().map(this::mine).toList(), page.nextCursor());
    }

    public AssignmentPageResponse assignments(LearningAssignmentQueries.AssignmentPage page) {
        var rows = page.items().stream().map(row -> assignment(row.assignment(), row.recipientDisplay())).toList();
        return new AssignmentPageResponse(rows, page.page(), page.pageSize(), page.totalItems());
    }

    public TaskStatisticsResponse statistics(LearningAssignmentQueries.TaskStatistics s) {
        return new TaskStatisticsResponse(s.activeAssignments(), s.completed(), s.notStarted(), s.pendingReview(),
                s.rejected(), s.overdue(), s.onTimeFirstSubmissions(), s.submissionCount(), s.resubmissionCount(),
                s.historicalAssignments(), s.revokedAssignments(), s.historicalCompleted(), time(s.asOf()), s.completionRate());
    }

    public MyAssignmentResponse mine(AssignmentView r) {
        var t=drafts.detail(r.task());
        return new MyAssignmentResponse(new AssignedTaskResponse(t.taskId(),t.title(),t.description(),t.status(),t.article(),
                t.requirements(),t.reviewRequired(),t.firstDeadline(),t.deadlineRevision(),t.createdAt(),t.updatedAt(),t.createdBy(),
                t.publishedAt(),t.closedAt(),t.cancelledAt(),t.cancelledBy(),t.cancellationReason(),t.managementTarget(),t.configurationVersion(),t.allowSupplement(),t.credit(),t.replacesTaskId(),null),assignment(r.assignment()));
    }
    public AssignmentResponse assignment(AssignmentDetail a) {
        return assignment(a, null);
    }
    public AssignmentResponse assignment(AssignmentDetail a, LearningTaskRecipientOptions.Display recipientDisplay) {
        return new AssignmentResponse(id(a.assignmentId()),id(a.taskId()),a.subject(),a.allocationStatus().name(),a.progress().name(),
                a.displayStatus(),time(a.assignedAt()),id(a.assignedBy()),time(a.confirmedAt()),time(a.firstSubmittedAt()),a.onTimeFirstSubmission(),
                nullable(a.latestSubmissionId()),time(a.supplementDeadline()),time(a.completedAt()),time(a.revokedAt()),nullable(a.revokedBy()),a.revocationReason(),nullable(a.confirmedByUserId()),a.confirmedBindingId(),recipientDisplay,time(a.effectiveFirstDeadline()),a.creditResult(),a.firstSubmissionWindow(),a.latestReviewCorrection(),nullable(a.carriedForwardFromAssignmentId()));
    }

    public String time(LocalDateTime value) { return value==null?null:value.atZone(TimeConfig.BUSINESS_ZONE).format(java.time.format.DateTimeFormatter.ISO_OFFSET_DATE_TIME); }
    private String id(long value) { return Long.toString(value); }
    private String nullable(Long value) { return value==null?null:value.toString(); }
}
