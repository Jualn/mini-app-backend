package cn.jualn.miniapp.module.points.service.export;

import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

public final class ServiceHoursWorkbook {
    static final String CONTENT_TYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private ServiceHoursWorkbook() {}

    public static byte[] records(List<ServiceHoursMapper.Recognition> records) {
        return export(book -> {
            var sheet = book.createSheet("Service records");
            values(sheet.createRow(0), "recordId", "organizationId", "personId", "personDisplayName", "itemTitle",
                    "sessionId", "category", "from", "through", "sourceOrdinal", "minutes", "state", "ruleVersion");
            int index = 1;
            for (var record : records) {
                if (index == 1048576) {
                    sheet = book.createSheet();
                    index = 0;
                }
                values(sheet.createRow(index++), record.id(), record.organization(), record.personId(), record.name(),
                        record.itemTitle(), record.sessionId(), record.category(), record.from(), record.through(),
                        record.ordinal(), record.minutes(), record.state(), record.ruleVersion());
            }
        });
    }

    public static byte[] template() {
        try (var workbook = new XSSFWorkbook(); var output = new ByteArrayOutputStream()) {
            var sheet = workbook.createSheet("Service hours");
            var text = workbook.createCellStyle();
            text.setDataFormat(workbook.createDataFormat().getFormat("@"));
            sheet.setDefaultColumnStyle(0, text);
            values(sheet.createRow(0), "studentNumber", "category", "title", "date", "minutes");
            workbook.write(output);
            return output.toByteArray();
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot write service import template", failure);
        }
    }

    public static byte[] report(Map<String,Object> snapshot, List<Map<String,Object>> rows) {
        return export(book -> {
            var metadata = book.createSheet("Report criteria");
            int index = 0;
            for (var entry : snapshot.entrySet()) {
                values(metadata.createRow(index++), entry.getKey(), entry.getValue());
            }
            var sheet = book.createSheet("Points");
            var names = Map.of("MAJOR_CLASS","majorClass","ADMISSION_YEAR","admissionYear","STAGE","stageId",
                    "COHORT","cohort","TRAINING_RESULT","trainingResult","MINUTES","minutes","COUNT","count","PROJECT_POINTS","points");
            var columns = new java.util.ArrayList<>(List.of("personId","displayName","totalPoints","project"));
            if (snapshot.get("criteria") instanceof Map<?,?> criteria && criteria.get("columns") instanceof List<?> selection) {
                for (Object key : selection) columns.add(names.get(key));
            } else columns.addAll(List.of("points","count","minutes"));
            values(sheet.createRow(0),columns.toArray());
            index = 1;
            for (var row : rows) {
                var projects = (List<?>) row.get("projects");
                for (var value : projects.isEmpty() ? List.of(Map.of()) : projects) {
                    var project = (Map<?,?>) value;
                    if (index == 1048576) {
                        sheet = book.createSheet();
                        values(sheet.createRow(0),columns.toArray());
                        index = 1;
                    }
                    var cells = new java.util.ArrayList<Object>();
                    for (var column : columns) {
                        var cell = row.containsKey(column) ? row.get(column) : project.get(column);
                        if (cell instanceof Map<?,?> cohort) cell = cohort.get("number");
                        cells.add(cell);
                    }
                    values(sheet.createRow(index++),cells.toArray());
                }
            }
        });
    }

    private static byte[] export(Consumer<SXSSFWorkbook> fill) {
        var book = new SXSSFWorkbook();
        try (book; var output = new ByteArrayOutputStream()) {
            fill.accept(book);
            book.write(output);
            return output.toByteArray();
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot write service workbook", failure);
        } finally {
            book.dispose();
        }
    }

    private static void values(Row row, Object... values) {
        for (int index = 0; index < values.length; index++) {
            Object value = values[index];
            if (value != null) row.createCell(index).setCellValue(value.toString());
        }
    }
}
