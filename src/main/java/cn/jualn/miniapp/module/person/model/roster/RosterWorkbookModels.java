package cn.jualn.miniapp.module.person.model.roster;

import java.util.List;

public final class RosterWorkbookModels {
    private RosterWorkbookModels() {}

    public record Columns(int realName,int studentNumber,int majorClass,int stageId,
                          Integer admissionYear, Integer cohortNumber, Integer stageEffectiveOn) {
        public Columns(int realName, int studentNumber, int majorClass, int stageId) {
            this(realName, studentNumber, majorClass, stageId, null, null, null);
        }
    }
    public record StageValue(String cellValue,String stageId) {}
    public record Mapping(int sheetIndex,int headerRow,Columns columns,List<StageValue> stageValues) {}
    public record Column(int sheetIndex,int columnIndex,String header) {}
    public record Sheet(int sheetIndex,String name,boolean hidden) {}
    public record WorkbookSheets(String importId,String version,List<Sheet> sheets) {}
    public record HeaderColumn(int columnIndex,String header,String cellType,boolean usable) {}
    public record HeaderColumns(String importId,String version,int sheetIndex,int headerRow,List<HeaderColumn> columns) {}
}
