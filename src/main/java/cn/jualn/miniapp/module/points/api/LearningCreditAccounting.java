package cn.jualn.miniapp.module.points.api;

import java.time.LocalDate;
import java.util.List;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;

/** Plan selection and learning credit facts owned by Points. Caller supplies its existing transaction. */
public interface LearningCreditAccounting {
    record OptionsPage(List<PlanOption> items, @JsonInclude(JsonInclude.Include.ALWAYS) String nextCursor) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record PlanOption(String planId, String revisionId, String organizationId, String planName, String effectiveFrom,
                      JsonNode rules, JsonNode classificationRules, JsonNode settings, JsonNode historyVisibility,
                      String publishedAt) {}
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
                        LocalDate creditedOn, boolean extended) {}

    OptionsPage options(long actor, String organization, int limit, String cursor);
    String validateSelection(String planId, String revisionId, String project);
    String historicalOrganization(String planId, String revisionId, String project);
    CreditEntry entry(String planId, long assignment);
    void revoke(String planId, long assignment, String reason);
    void update(CreditUpdate update);
    CreditProjection projection(String planId, long assignment);
}
