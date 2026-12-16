package cn.jualn.miniapp.module.person.web.roster;

import cn.jualn.miniapp.module.person.model.roster.RosterCompleteness;
import cn.jualn.miniapp.module.person.model.roster.RosterEntryModels;
import cn.jualn.miniapp.module.person.model.roster.RosterImportBatch;
import cn.jualn.miniapp.module.person.model.roster.RosterImportModels;
import cn.jualn.miniapp.module.person.model.roster.RosterImportResults;
import cn.jualn.miniapp.module.person.model.roster.RosterWorkbookModels;
import cn.jualn.miniapp.module.person.web.PersonConverter;
import java.util.List;
import java.util.function.Function;

public final class RosterResponseMapper {
    private RosterResponseMapper() {}

    public static RosterResponses.Import rosterImport(RosterImportBatch value) {
        var columns = map(value.columns(), c -> new RosterResponses.Column(c.sheetIndex(), c.columnIndex(), c.header()));
        return new RosterResponses.Import(value.importId(), value.organizationId(), value.sourceReference(), value.state(),
                columns, value.version(), value.expiresAt(), value.rowCount(), value.invalidRowCount(), value.importedCount(),
                mapping(value.mapping()), value.namespace(), value.fileStatus(), value.fileRetainUntil(),
                value.planId(), value.planExpiresAt());
    }

    private static RosterResponses.Mapping mapping(RosterWorkbookModels.Mapping mapping) {
        if (mapping == null) return null;
        var columns = mapping.columns();
        var wire = new RosterResponses.MappingColumns(columns.realName(), columns.studentNumber(),
                columns.majorClass() == 0 ? null : columns.majorClass(), columns.stageId(),
                columns.admissionYear(), columns.cohortNumber(), columns.stageEffectiveOn());
        return new RosterResponses.Mapping(mapping.sheetIndex(), mapping.headerRow(), wire,
                map(mapping.stageValues(), v -> new RosterResponses.StageValue(v.cellValue(), v.stageId())));
    }

    public static RosterResponses.Entry entry(RosterEntryModels.Entry value) {
        return new RosterResponses.Entry(value.rosterEntryId(), value.organizationId(), value.realName(),
                value.studentNumberMasked(), value.majorClass(), value.expectedStageId(), value.baselineStatus(),
                value.sourceReference(), value.version(), value.personId(), value.accountBindingState(),
                value.personIdentity() == null ? null : PersonConverter.identity(value.personIdentity()));
    }

    public static RosterResponses.PreviewPage preview(RosterImportModels.PreviewPage value) {
        var review = value.review();
        var reverse = review == null ? null : new RosterResponses.ReviewPage(map(review.missingMembers(),
                m -> new RosterResponses.MissingMember(m.membershipId(), m.realName())), review.totalMissingMembers());
        return new RosterResponses.PreviewPage(map(value.items(), RosterResponseMapper::row), value.page(),
                value.pageSize(), value.totalItems(), value.evaluatedAt(), value.importId(), value.version(),
                value.sheetIndex(), value.headerRow(), value.planId(), value.planExpiresAt(), reverse);
    }

    private static RosterResponses.PreviewRow row(RosterImportModels.PreviewRow value) {
        var errors = map(value.errors(), e -> new RosterResponses.RowError(e.field(), e.code(), e.columnIndex(), e.reason(), e.detail()));
        var r = value.resolution();
        var resolution = r == null ? null : new RosterResponses.Resolution(r.visibility(), r.outcome(),
                r.membershipAction(), r.personAction(), r.personId(), r.sourceAction());
        var m = value.personnelMatch();
        var match = m == null ? null : new RosterResponses.PersonnelMatch(m.outcome(), m.current(), m.issue(), m.personId(),
                m.editableFields(), map(m.candidates(), c -> new RosterResponses.PersonnelCandidate(
                        c.personId(), c.realName(), c.membershipId())), m.membershipId());
        return new RosterResponses.PreviewRow(value.rowNumber(), value.realName(), value.studentNumber(), value.majorClass(),
                value.stageId(), errors, resolution, match, value.admissionYear(), value.cohortNumber(),
                value.cohortId(), value.stageEffectiveOn());
    }

    public static RosterResponses.WorkbookSheets sheets(RosterWorkbookModels.WorkbookSheets value) {
        return new RosterResponses.WorkbookSheets(value.importId(), value.version(),
                map(value.sheets(), s -> new RosterResponses.Sheet(s.sheetIndex(), s.name(), s.hidden())));
    }

    public static RosterResponses.HeaderColumns columns(RosterWorkbookModels.HeaderColumns value) {
        return new RosterResponses.HeaderColumns(value.importId(), value.version(), value.sheetIndex(), value.headerRow(),
                map(value.columns(), c -> new RosterResponses.HeaderColumn(c.columnIndex(), c.header(), c.cellType(), c.usable())));
    }

    public static RosterResponses.CreationRecovery recovery(RosterImportModels.CreationRecovery value) {
        return new RosterResponses.CreationRecovery(value.state(), value.importId());
    }

    static RosterResponses.OrganizationImport organizationImport(RosterImportModels.OrganizationImport value) {
        return new RosterResponses.OrganizationImport(value.importId(), value.sourceReference(), value.committedAt(),
                value.importedCount());
    }

    static RosterResponses.ImportResults results(RosterImportResults value) {
        var t = value.totals();
        var totals = t == null ? null : new RosterResponses.ImportTotals(t.created(), t.reused(), t.corrected(),
                t.joined(), t.removed(), t.unchanged(), t.skipped());
        return new RosterResponses.ImportResults(map(value.items(), RosterResponseMapper::effect),
                value.page(), value.pageSize(), value.totalItems(), totals, value.rosterConclusion());
    }

    private static RosterResponses.ImportEffect effect(RosterImportResults.ImportEffect value) {
        var s = value.source();
        var source = s == null ? null : new RosterResponses.ImportSource(s.realName(), s.studentNumberMasked(),
                s.majorClass(), s.stageId(), s.admissionYear(), s.cohortId(), s.stageEffectiveOn());
        return new RosterResponses.ImportEffect(value.sequence(), value.organizationId(), value.actions(),
                value.matchOutcome(), value.decision(), value.issue(), source, value.membershipId(),
                value.basis(), value.correctedFields());
    }

    static RosterResponses.Completeness completeness(RosterCompleteness value) {
        return new RosterResponses.Completeness(value.organizationId(), value.status(), value.verification(),
                value.membershipVersion(), value.version(), value.evaluatedAt(), value.confirmedMembershipVersion(),
                value.confirmedByUserId(), value.confirmedAt(), value.verificationReference(), value.lastChangeId());
    }

    static RosterResponses.CompletenessEvent event(RosterCompleteness.RosterEvent value) {
        return new RosterResponses.CompletenessEvent(value.changeId(), value.organizationId(), value.action(),
                value.recordedAt(), value.membershipVersion(), value.operatorUserId(), value.reason(), value.verificationReference());
    }

    private static <T, R> List<R> map(List<T> source, Function<T, R> convert) {
        return source == null ? null : source.stream().map(item -> item == null ? null : convert.apply(item)).toList();
    }
}
