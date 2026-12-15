package cn.jualn.miniapp.module.points.api;

import java.time.LocalDate;
import java.util.Map;

/** Plan selection and learning credit facts owned by Points. Caller supplies its existing transaction. */
public interface LearningCreditAccounting {
    Map<String, Object> options(long actor, String organization, int limit, String cursor);
    String validateSelection(String planId, String revisionId, String project);
    String historicalOrganization(String planId, String revisionId, String project);
    Map<String, Object> entry(String planId, long assignment);
    void revoke(String planId, long assignment, String reason);
    void update(String planId, String revisionId, String person, long task, long assignment,
                long submission, LocalDate from, LocalDate through, String review, boolean eligible,
                String project, LocalDate creditedOn, boolean extended);
    Map<String, Object> projection(String planId, long assignment);
}
