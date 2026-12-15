package cn.jualn.miniapp.module.person.web.roster;

import cn.jualn.miniapp.module.person.model.roster.RosterImportModels;
import cn.jualn.miniapp.module.person.model.roster.RosterWorkbookModels;


import cn.jualn.miniapp.module.person.web.PersonCountSerializer;
import cn.jualn.miniapp.module.person.web.PersonVO;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import java.time.Instant;
import java.util.List;

public final class RosterResponses {
    private RosterResponses() {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Import(String importId,String organizationId,String sourceReference,String state,List<RosterWorkbookModels.Column> columns,String version,Instant expiresAt,Integer rowCount,Integer invalidRowCount,Integer importedCount,Mapping mapping,String namespace,String fileStatus,Instant fileRetainUntil,String planId,Instant planExpiresAt) {}
    public record Mapping(int sheetIndex, int headerRow, MappingColumns columns, List<RosterWorkbookModels.StageValue> stageValues) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record MappingColumns(int realName, int studentNumber, Integer majorClass, int stageId,
                                 Integer admissionYear, Integer cohortNumber, Integer stageEffectiveOn) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Entry(String rosterEntryId,String organizationId,String realName,String studentNumberMasked,String majorClass,String expectedStageId,String baselineStatus,String sourceReference,String version,String personId,String accountBindingState,PersonVO.Identity personIdentity) {
        @com.fasterxml.jackson.annotation.JsonProperty public String sourceEffect() { return "TRACE_ONLY"; }
    }
    public record PreviewPage(java.util.List<RosterImportModels.PreviewRow> items,int page,int pageSize,@JsonSerialize(using=PersonCountSerializer.class) long totalItems,Instant evaluatedAt,String importId,String version,int sheetIndex,int headerRow,String planId,Instant planExpiresAt,@com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) RosterImportModels.RosterReviewPage review) {}
    public record WorkbookSheets(String importId,String version,List<RosterWorkbookModels.Sheet> sheets) {}
    public record HeaderColumns(String importId,String version,int sheetIndex,int headerRow,List<RosterWorkbookModels.HeaderColumn> columns) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CreationRecovery(String state,String importId) {}
}
