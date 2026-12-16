package cn.jualn.miniapp.module.person.model.roster;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/** Immutable historical effects. Source is masked, unlike the creator's limited-lifetime workbook preview. */
public record RosterImportResults(List<ImportEffect> items, int page, int pageSize, int totalItems,
                                  ImportTotals totals, @JsonInclude(JsonInclude.Include.NON_NULL) String rosterConclusion) {
    public RosterImportResults(List<ImportEffect> items, int page, int pageSize, int totalItems, ImportTotals totals) {
        this(items, page, pageSize, totalItems, totals, null);
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ImportSource(String realName, String studentNumberMasked, String majorClass, String stageId,
                               Integer admissionYear, String cohortId, java.time.LocalDate stageEffectiveOn) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ImportEffect(int sequence, String organizationId, List<String> actions, String matchOutcome,
                               String decision, String issue, ImportSource source, String membershipId, String basis,
                               List<String> correctedFields) {
        public ImportEffect(int sequence, String organizationId, List<String> actions, String matchOutcome,
                            String decision, String issue, ImportSource source, String membershipId, String basis) {
            this(sequence, organizationId, actions, matchOutcome, decision, issue, source, membershipId, basis, null);
        }
        public ImportEffect(int sequence, String organizationId, List<String> actions, String matchOutcome,
                            String decision, String issue, ImportSource source) {
            this(sequence, organizationId, actions, matchOutcome, decision, issue, source, null, null);
        }
    }
    public record ImportTotals(int created, int reused, int corrected, int joined, int removed, int unchanged, int skipped) {}
}
