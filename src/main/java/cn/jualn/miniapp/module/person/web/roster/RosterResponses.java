package cn.jualn.miniapp.module.person.web.roster;

import cn.jualn.miniapp.module.person.web.PersonCountSerializer;
import cn.jualn.miniapp.module.person.web.PersonVO;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Fixed roster wire projections. Private workbook cells are not part of committed import history. */
public final class RosterResponses {
    private RosterResponses() {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Import(String importId, String organizationId, String sourceReference, String state,
                         List<Column> columns, String version, Instant expiresAt, Integer rowCount,
                         Integer invalidRowCount, Integer importedCount, Mapping mapping, String namespace,
                         String fileStatus, Instant fileRetainUntil, String planId, Instant planExpiresAt) {}

    public record Column(int sheetIndex, int columnIndex, String header) {}
    public record Mapping(int sheetIndex, int headerRow, MappingColumns columns, List<StageValue> stageValues) {}
    public record StageValue(String cellValue, String stageId) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record MappingColumns(int realName, int studentNumber, Integer majorClass, int stageId,
                                 Integer admissionYear, Integer cohortNumber, Integer stageEffectiveOn) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Entry(String rosterEntryId, String organizationId, String realName, String studentNumberMasked,
                        String majorClass, String expectedStageId, String baselineStatus, String sourceReference,
                        String version, String personId, String accountBindingState, PersonVO.Identity personIdentity) {
        @JsonProperty public String sourceEffect() { return "TRACE_ONLY"; }
    }

    public record PreviewPage(List<PreviewRow> items, int page, int pageSize,
                              @JsonSerialize(using = PersonCountSerializer.class) long totalItems,
                              Instant evaluatedAt, String importId, String version, int sheetIndex, int headerRow,
                              String planId, Instant planExpiresAt,
                              @JsonInclude(JsonInclude.Include.NON_NULL) ReviewPage review) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PreviewRow(int rowNumber, String realName, String studentNumber, String majorClass, String stageId,
                             List<RowError> errors, Resolution resolution, PersonnelMatch personnelMatch,
                             Integer admissionYear, Integer cohortNumber, String cohortId, LocalDate stageEffectiveOn) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RowError(String field, String code, Integer columnIndex, String reason, String detail) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Resolution(String visibility, String outcome, String membershipAction, String personAction,
                             String personId, String sourceAction) {}

    /** The key set of current is authorization-dependent. Explicit null and non-disclosure are not equivalent. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PersonnelMatch(String outcome, Map<String, Object> current, String issue, String personId,
                                 List<String> editableFields, List<PersonnelCandidate> candidates, String membershipId) {}
    public record PersonnelCandidate(String personId, String realName, String membershipId) {}
    public record MissingMember(String membershipId, String realName) {}
    public record ReviewPage(List<MissingMember> missingMembers, long totalMissingMembers) {}

    public record WorkbookSheets(String importId, String version, List<Sheet> sheets) {}
    public record Sheet(int sheetIndex, String name, boolean hidden) {}
    public record HeaderColumns(String importId, String version, int sheetIndex, int headerRow, List<HeaderColumn> columns) {}
    public record HeaderColumn(int columnIndex, String header, String cellType, boolean usable) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CreationRecovery(String state, String importId) {}

    public record DraftImport(String importId, String sourceReference, String state, Instant expiresAt) {}
    public record OrganizationImport(String importId, String sourceReference, Instant committedAt, int importedCount) {}

    public record ImportResults(List<ImportEffect> items, int page, int pageSize, int totalItems, ImportTotals totals,
                                @JsonInclude(JsonInclude.Include.NON_NULL) String rosterConclusion) {}
    public record ImportTotals(int created, int reused, int corrected, int joined, int removed, int unchanged, int skipped) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ImportEffect(int sequence, String organizationId, List<String> actions, String matchOutcome,
                               String decision, String issue, ImportSource source, String membershipId, String basis,
                               List<String> correctedFields) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ImportSource(String realName, String studentNumberMasked, String majorClass, String stageId,
                               Integer admissionYear, String cohortId, LocalDate stageEffectiveOn) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Completeness(String organizationId, String status, String verification, String membershipVersion,
                               String version, Instant evaluatedAt, String confirmedMembershipVersion,
                               String confirmedByUserId, Instant confirmedAt, String verificationReference,
                               String lastChangeId) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CompletenessEvent(String changeId, String organizationId, String action, Instant recordedAt,
                                    String membershipVersion, String operatorUserId, String reason, String verificationReference) {}
}
