package cn.jualn.miniapp.module.points.service.imports;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import static cn.jualn.miniapp.module.points.model.ServiceHoursProblems.invalid;
import static cn.jualn.miniapp.module.points.model.PointsCalendar.date;
import static cn.jualn.miniapp.module.points.service.hours.ServiceRecognition.CATEGORIES;

final class ServiceImportWorkbook {
    private static final Pattern VOLUNTEER_DATE =
            Pattern.compile("^(\\d{2})\\.(\\d{1,2})\\.(\\d{1,2})(?:-(\\d{1,2}))?[\\s_-]*(.*)$");
    private static final Pattern DUTY_COLUMN = Pattern.compile("^第(.+)次值班时长/min$");
    private static final List<String> STANDARD = List.of("studentNumber", "category", "title", "date", "minutes");

    record RowData(String sheet, int row, Integer column, String student, String name, String majorClass, String category,
                   String title, LocalDate from, LocalDate through, String ordinal, Integer minutes, String invalid) {}

    private ServiceImportWorkbook() {}

    static List<RowData> read(byte[] content, String format, LocalDate periodFrom, LocalDate periodThrough) {
        var result = new ArrayList<RowData>();
        try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(content))) {
            for (Sheet sheet : workbook) {
                String name = sheet.getSheetName();
                if (name.contains("汇总") || name.contains("总表") || name.equalsIgnoreCase("summary")) continue;
                var header = header(sheet, format);
                if (header == null) continue;
                for (Row row : sheet) {
                    if (row.getRowNum() <= header.row()) continue;
                    switch (format) {
                        case "STANDARD" -> standard(sheet, row, header.columns(), result);
                        case "LEGACY_VOLUNTEERING" -> volunteering(sheet, row, header.columns(), result);
                        case "LEGACY_DUTY" -> duty(sheet, row, header.columns(), periodFrom, periodThrough, result);
                        default -> throw invalid("format");
                    }
                }
            }
        } catch (IOException | IllegalArgumentException failure) {
            throw invalid("file");
        }
        return List.copyOf(result);
    }

    private record Header(int row, Map<String,Integer> columns) {}

    private static Header header(Sheet sheet, String format) {
        for (Row row : sheet) {
            if (row.getRowNum() > sheet.getFirstRowNum() + 30) break;
            var columns = new HashMap<String,Integer>();
            for (Cell cell : row) {
                String header = string(cell);
                if (header != null) columns.putIfAbsent(header.strip(), cell.getColumnIndex());
            }
            boolean recognized = switch (format) {
                case "STANDARD" -> columns.keySet().containsAll(STANDARD);
                case "LEGACY_VOLUNTEERING" -> columns.keySet().containsAll(List.of("姓名", "班级", "志愿时长/min"));
                case "LEGACY_DUTY" -> columns.keySet().containsAll(List.of("姓名", "班级"))
                        && columns.keySet().stream().anyMatch(name -> DUTY_COLUMN.matcher(name).matches());
                default -> false;
            };
            if (recognized) return new Header(row.getRowNum(), columns);
        }
        return null;
    }

    private static void standard(Sheet sheet, Row row, Map<String,Integer> columns, List<RowData> result) {
        var value = row.getCell(columns.get("minutes"));
        if (ignore(value)) return;
        String student = string(row.getCell(columns.get("studentNumber")));
        String category = string(row.getCell(columns.get("category")));
        String title = string(row.getCell(columns.get("title")));
        LocalDate date = day(row.getCell(columns.get("date")));
        Integer minutes = duration(value);
        String issue = student == null || student.length() > 100 || category == null || !CATEGORIES.contains(category)
                || title == null || title.length() > 200 || date == null || minutes == null ? "标准明细单元格无效" : null;
        add(result, new RowData(sheet.getSheetName(), row.getRowNum() + 1, null, student, null, null, category,
                title, date, date, null, minutes, issue));
    }

    private static void volunteering(Sheet sheet, Row row, Map<String,Integer> columns, List<RowData> result) {
        var value = row.getCell(columns.get("志愿时长/min"));
        if (ignore(value)) return;
        String name = string(row.getCell(columns.get("姓名")));
        String majorClass = string(row.getCell(columns.get("班级")));
        if (summary(name)) return;
        Integer minutes = duration(value);
        var matcher = VOLUNTEER_DATE.matcher(sheet.getSheetName());
        LocalDate from = null;
        LocalDate through = null;
        String title = sheet.getSheetName();
        if (matcher.matches()) {
            try {
                from = LocalDate.of(2000 + Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2)),
                        Integer.parseInt(matcher.group(3)));
                through = matcher.group(4) == null ? from : from.withDayOfMonth(Integer.parseInt(matcher.group(4)));
                if (!matcher.group(5).isBlank()) title = matcher.group(5);
            } catch (DateTimeException ignored) {
                // Invalid source dates are visible in the preview.
            }
        }
        String issue = minutes == null || from == null || through == null || through.isBefore(from)
                ? "历史志愿明细或表名日期无效" : null;
        String ordinal = through == null || through.equals(from) ? null : sheet.getSheetName();
        add(result, new RowData(sheet.getSheetName(), row.getRowNum() + 1, columns.get("志愿时长/min") + 1,
                null, name, majorClass, "VOLUNTEERING", title, from, through, ordinal, minutes, issue));
    }

    private static void duty(Sheet sheet, Row row, Map<String,Integer> columns, LocalDate from, LocalDate through,
                             List<RowData> result) {
        String name = string(row.getCell(columns.get("姓名")));
        String majorClass = string(row.getCell(columns.get("班级")));
        if (summary(name)) return;
        for (var column : columns.entrySet().stream().sorted(Map.Entry.comparingByValue()).toList()) {
            var matcher = DUTY_COLUMN.matcher(column.getKey());
            if (!matcher.matches()) continue;
            var value = row.getCell(column.getValue());
            if (ignore(value)) continue;
            Integer minutes = duration(value);
            String ordinal = matcher.group(1);
            add(result, new RowData(sheet.getSheetName(), row.getRowNum() + 1, column.getValue() + 1, null, name,
                    majorClass, "DUTY_SERVICE", sheet.getSheetName(), from, through, ordinal, minutes,
                    minutes == null ? "历史值班明细时长无效" : null));
        }
    }

    private static void add(List<RowData> rows, RowData row) {
        if (rows.size() == 5000) throw invalid("file");
        rows.add(row);
    }

    private static boolean summary(String name) {
        return name != null && List.of("合计", "总计", "汇总", "小计").contains(name);
    }

    private static boolean ignore(Cell cell) {
        return cell == null || cell.getCellType() == CellType.BLANK
                || cell.getCellType() == CellType.NUMERIC && cell.getNumericCellValue() == 0;
    }

    private static String string(Cell cell) {
        if (cell == null || cell.getCellType() != CellType.STRING) return null;
        String value = cell.getStringCellValue().strip();
        return value.isBlank() ? null : value;
    }

    private static LocalDate day(Cell cell) {
        if (cell != null && cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
            return cell.getLocalDateTimeCellValue().toLocalDate();
        }
        try {
            return date(string(cell), "date");
        } catch (cn.jualn.miniapp.common.exception.ContractProblemException failure) {
            return null;
        }
    }

    private static Integer duration(Cell cell) {
        if (cell.getCellType() != CellType.NUMERIC || DateUtil.isCellDateFormatted(cell)) return null;
        double value = cell.getNumericCellValue();
        return value > 0 && value <= Integer.MAX_VALUE && value == Math.floor(value) ? (int) value : null;
    }
}
