package cn.jualn.miniapp.module.learningtask.web.assignment;

public record TaskStatisticsResponse(int activeAssignments, int completed, int notStarted, int pendingReview, int rejected,
                         int overdue,
                         int onTimeFirstSubmissions, int submissionCount, int resubmissionCount,
                         int historicalAssignments,
                         int revokedAssignments, int historicalCompleted, String asOf, Double completionRate) {
}
