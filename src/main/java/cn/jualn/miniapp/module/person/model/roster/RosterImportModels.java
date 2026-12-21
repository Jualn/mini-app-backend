package cn.jualn.miniapp.module.person.model.roster;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

/** Encrypted source rows and authorized preview projections; never substitute them for commit decisions. */
public final class RosterImportModels {
    private RosterImportModels() {}

    public record MissingMember(String membershipId, String realName) {}
    public record RosterReviewPage(List<MissingMember> missingMembers, long totalMissingMembers) {}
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
    public record DraftImport(String importId, String sourceReference, String state, Instant expiresAt) {}
    public record OrganizationImport(String importId, String sourceReference, Instant committedAt, int importedCount) {}
    @JsonInclude(JsonInclude.Include.NON_NULL) public record Resolution(String visibility,String outcome,String membershipAction,String personAction,String personId,String sourceAction) {}
    /** Encrypted entry / parsed-row values, never a history or HTTP projection. */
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

}
