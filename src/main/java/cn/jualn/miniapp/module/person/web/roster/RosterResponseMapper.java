package cn.jualn.miniapp.module.person.web.roster;

import cn.jualn.miniapp.module.person.model.roster.RosterEntryModels;
import cn.jualn.miniapp.module.person.model.roster.RosterImportModels;
import cn.jualn.miniapp.module.person.model.roster.RosterWorkbookModels;


import cn.jualn.miniapp.module.person.web.PersonConverter;

public final class RosterResponseMapper {
    private RosterResponseMapper() {}
    public static RosterResponses.Import rosterImport(RosterImportModels.Import b) {return new RosterResponses.Import(b.importId(),b.organizationId(),b.sourceReference(),b.state(),b.columns(),b.version(),b.expiresAt(),b.rowCount(),b.invalidRowCount(),b.importedCount(),mapping(b.mapping()),b.namespace(),b.fileStatus(),b.fileRetainUntil(),b.planId(),b.planExpiresAt());}
    private static RosterResponses.Mapping mapping(RosterWorkbookModels.Mapping mapping) {
        if (mapping == null) return null;
        var columns = mapping.columns();
        var wire = new RosterResponses.MappingColumns(columns.realName(), columns.studentNumber(),
                columns.majorClass() == 0 ? null : columns.majorClass(), columns.stageId(),
                columns.admissionYear(), columns.cohortNumber(), columns.stageEffectiveOn());
        return new RosterResponses.Mapping(mapping.sheetIndex(), mapping.headerRow(), wire, mapping.stageValues());
    }
    public static RosterResponses.Entry entry(RosterEntryModels.Entry b) {return new RosterResponses.Entry(b.rosterEntryId(),b.organizationId(),b.realName(),b.studentNumberMasked(),b.majorClass(),b.expectedStageId(),b.baselineStatus(),b.sourceReference(),b.version(),b.personId(),b.accountBindingState(),b.personIdentity()==null?null:PersonConverter.identity(b.personIdentity()));}
    public static RosterResponses.PreviewPage preview(RosterImportModels.PreviewPage b) {return new RosterResponses.PreviewPage(b.items(),b.page(),b.pageSize(),b.totalItems(),b.evaluatedAt(),b.importId(),b.version(),b.sheetIndex(),b.headerRow(),b.planId(),b.planExpiresAt(),b.review());}
    public static RosterResponses.WorkbookSheets sheets(RosterWorkbookModels.WorkbookSheets b) {return new RosterResponses.WorkbookSheets(b.importId(),b.version(),b.sheets());}
    public static RosterResponses.HeaderColumns columns(RosterWorkbookModels.HeaderColumns b) {return new RosterResponses.HeaderColumns(b.importId(),b.version(),b.sheetIndex(),b.headerRow(),b.columns());}
    public static RosterResponses.CreationRecovery recovery(RosterImportModels.CreationRecovery b) {return new RosterResponses.CreationRecovery(b.state(),b.importId());}
}
