package cn.jualn.miniapp.module.person.model.roster;

import java.util.List;
import java.util.Map;

/** A plan's workbook selection, bound to an uploaded version and its parsed plan, not the file itself. */
public record PersonnelWorkbook(String importId, String parsedPlanId, String version, List<Integer> skipRows,
                                RosterImportCommand.ReviewDecision review, List<Integer> keepCurrentRows,
                                List<RowCorrection> corrections) {
    public record RowCorrection(int rowNumber, String personId, Map<String, Object> fields) {}
}
