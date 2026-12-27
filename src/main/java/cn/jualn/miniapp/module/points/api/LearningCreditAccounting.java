package cn.jualn.miniapp.module.points.api;

import java.time.LocalDate;
import java.util.List;
import com.fasterxml.jackson.annotation.JsonInclude;


/** Plan selection and learning credit facts owned by Points. Caller supplies its existing transaction. */
public interface LearningCreditAccounting {
    record OptionsPage(List<PlanOption> items, @JsonInclude(JsonInclude.Include.ALWAYS) String nextCursor) {}
    record PlanOption(String planId, String revisionId, String organizationId, String planName, String effectiveFrom,
                      List<LearningPointsRule> rules, String deadlinePolicy) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record LearningPointsRule(String project, String kind, String points, String name) {}
    /** Internal minimal facts for a saved learning reward; caller must check task scope before display. */
    record RewardSummary(String organizationId, String planName, String ruleName, String points, String deadlinePolicy) {}
    record PlanRevision(String planId, String revisionId) {}
    record CreditPeriod(LocalDate from, LocalDate through) {}
    record LearningSource(String kind, String taskId, String assignmentId, String submissionId) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record CreditEntry(String entryId, String personId, String organizationId, PlanRevision plan, String project,
                       LocalDate creditedOn, CreditPeriod scopePeriod, LearningSource source, String state,
                       String reasonCode, String title, String statusText, String points, Integer minutes,
                       String postedAt, String updatedAt, String version, String previousPoints, String changeReason) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record CreditProjection(String state, String statusText, String entryId, String points) {}
    record CreditUpdate(String planId, String revisionId, String person, long task, long assignment, long submission,
                        LocalDate from, LocalDate through, String review, boolean eligible, String project,
                        LocalDate creditedOn, boolean extended) {
        public CreditUpdate {
            if (creditedOn == null || creditedOn.getYear() < 1000 || creditedOn.getYear() > 9999
                    || from == null || through == null || creditedOn.isBefore(from) || creditedOn.isAfter(through))
                throw new IllegalArgumentException("Learning credit requires an explicit date within its scope");
        }
    }

    OptionsPage options(long actor, String organization, int limit, String cursor);
    String validateSelection(String planId, String revisionId, String project);
    String historicalOrganization(String planId, String revisionId, String project);
    RewardSummary rewardSummary(String planId, String revisionId, String project);
    CreditEntry entry(String planId, long assignment);
    void revoke(String planId, long assignment, String reason);
    void update(CreditUpdate update);
    CreditProjection projection(String planId, long assignment);
}
