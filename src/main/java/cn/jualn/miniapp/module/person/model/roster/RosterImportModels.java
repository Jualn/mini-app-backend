package cn.jualn.miniapp.module.person.model.roster;

import cn.jualn.miniapp.module.person.model.PersonnelQueryModels.Resource;
import cn.jualn.miniapp.module.person.model.roster.RosterWorkbookModels.Column;
import cn.jualn.miniapp.module.person.model.roster.RosterWorkbookModels.Mapping;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

public final class RosterImportModels {
    private RosterImportModels() {}

    public record Commit(String reason,String verificationReference,Boolean confirmSource,String planId,List<Integer> skipRows,
                         @JsonInclude(JsonInclude.Include.NON_NULL) ReviewDecision review) {
        public Commit(String reason,String verificationReference,Boolean confirmSource,String planId,List<Integer> skipRows) {
            this(reason, verificationReference, confirmSource, planId, skipRows, null);
        }
        public Commit(String reason,String verificationReference,Boolean confirmSource,String planId) {
            this(reason, verificationReference, confirmSource, planId, List.of());
        }
    }
    public record ReviewDecision(List<MissingMemberDecision> decisions) {}
    public record MissingMemberDecision(String membershipId, String action, String basis) {}
    public record MissingMember(String membershipId, String realName) {}
    public record RosterReviewPage(List<MissingMember> missingMembers, long totalMissingMembers) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Import(String importId,String organizationId,String sourceReference,String state,List<Column> columns,
                         String version,Instant expiresAt,Integer rowCount,Integer invalidRowCount,Integer importedCount,Mapping mapping,String namespace,String fileStatus,Instant fileRetainUntil,String planId,Instant planExpiresAt) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RowError(String field,String code,Integer columnIndex,String reason,String detail) {
        public RowError(String field,String code) {this(field,code,null,null,null);}
    }
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PreviewRow(int rowNumber,String realName,String studentNumber,String majorClass,String stageId,
                             List<RowError> errors,Resolution resolution,PersonnelMatch personnelMatch,
                             Integer admissionYear, Integer cohortNumber, String cohortId, java.time.LocalDate stageEffectiveOn) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PersonnelMatch(String outcome, java.util.Map<String, Object> current, String issue,
                                 String personId, List<String> editableFields, List<PersonnelCandidate> candidates, String membershipId) {
        public PersonnelMatch(String outcome, java.util.Map<String, Object> current, String issue) {
            this(outcome, current, issue, null, null, null, null);
        }
    }
    public record PersonnelCandidate(String personId, String realName, String membershipId) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ImportSource(String realName, String studentNumberMasked, String majorClass, String stageId,
                               Integer admissionYear, String cohortId, java.time.LocalDate stageEffectiveOn) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ImportEffect(int sequence, String organizationId, List<String> actions, String matchOutcome,
                               String decision, String issue, ImportSource source, String membershipId, String basis,
                               java.util.List<String> correctedFields) {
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
    public record ImportResults(List<ImportEffect> items, int page, int pageSize, int totalItems, ImportTotals totals, @JsonInclude(JsonInclude.Include.NON_NULL) String rosterConclusion) {
        public ImportResults(List<ImportEffect> items, int page, int pageSize, int totalItems, ImportTotals totals) {
            this(items, page, pageSize, totalItems, totals, null);
        }
    }
    public record OrganizationImport(String importId, String sourceReference, Instant committedAt, int importedCount) {}
    /** Encrypted persistence payload only. */
    @JsonInclude(JsonInclude.Include.NON_NULL) public record Resolution(String visibility,String outcome,String membershipAction,String personAction,String personId,String sourceAction) {}
    public record PrivateValues(String realName,String studentNumber,String majorClass) {}
    public record ParsedRow(int rowNumber,PrivateValues values,String stageId,List<RowError> errors,
                            Integer admissionYear, Integer cohortNumber, String cohortId, java.time.LocalDate stageEffectiveOn) {
        public ParsedRow(int rowNumber, PrivateValues values, String stageId, List<RowError> errors) {
            this(rowNumber, values, stageId, errors, null, null, null, null);
        }
    }
    public record PreviewPage(List<PreviewRow> items,int page,int pageSize,long totalItems,Instant evaluatedAt,String importId,String version,int sheetIndex,int headerRow,String planId,Instant planExpiresAt,RosterReviewPage review) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CreationRecovery(String state,String importId) {}
    public record UploadFingerprint(String organizationId,String sourceReference,String fileFingerprint) {}
    public record UploadReservation(UploadFingerprint command,Resource<Import> completed) {}
}
