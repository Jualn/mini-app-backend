package cn.jualn.miniapp.module.points.service.hours;

import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

final class ServiceHoursWorkbook {
    static final String CONTENT_TYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private ServiceHoursWorkbook() {}

    static byte[] records(List<ServiceHoursMapper.Recognition> records) {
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

    static byte[] template() {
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

    static byte[] report(Map<String,Object> snapshot, List<Map<String,Object>> rows) {
        return export(book -> {
            var metadata = book.createSheet("Report criteria");
            int index = 0;
            for (var entry : snapshot.entrySet()) {
                values(metadata.createRow(index++), entry.getKey(), entry.getValue());
            }
            var sheet = book.createSheet("Points");
            values(sheet.createRow(0), "personId", "displayName", "totalPoints", "project", "points", "count", "minutes");
            index = 1;
            for (var row : rows) {
                var projects = (List<?>) row.get("projects");
                if (projects.isEmpty()) {
                    values(sheet.createRow(index++), row.get("personId"), row.get("displayName"), row.get("totalPoints"));
                }
                for (var value : projects) {
                    var project = (Map<?,?>) value;
                    if (index == 1048576) {
                        sheet = book.createSheet();
                        index = 0;
                    }
                    values(sheet.createRow(index++), row.get("personId"), row.get("displayName"), row.get("totalPoints"),
                            project.get("project"), project.get("points"), project.get("count"), project.get("minutes"));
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
