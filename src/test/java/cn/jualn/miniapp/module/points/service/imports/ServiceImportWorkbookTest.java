package cn.jualn.miniapp.module.points.service.imports;


import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

class ServiceImportWorkbookTest {
    @Test
    void keepsVolunteeringDateRangeAndSkipsSummaryRows() throws Exception {
        byte[] bytes = workbook(book -> {
            var sheet = book.createSheet("25.3.2-4 志愿活动");
            cells(sheet.createRow(0), "姓名", "班级", "志愿时长/min");
            var detail = sheet.createRow(1);
            cells(detail, "甲", "一班");
            detail.createCell(2).setCellValue(20);
            var total = sheet.createRow(2);
            cells(total, "合计");
            total.createCell(2).setCellFormula("SUM(C2:C2)");
            var summary = book.createSheet("汇总");
            cells(summary.createRow(0), "姓名", "班级", "志愿时长/min");
            var skipped = summary.createRow(1);
            cells(skipped, "乙", "二班");
            skipped.createCell(2).setCellValue(60);
        });
        var rows = ServiceImportWorkbook.read(bytes, "LEGACY_VOLUNTEERING", null, null);
        assertEquals(1, rows.size());
        var row = rows.get(0);
        assertEquals(LocalDate.of(2025, 3, 2), row.from());
        assertEquals(LocalDate.of(2025, 3, 4), row.through());
        assertEquals("志愿活动", row.title());
        assertEquals(20, row.minutes());
        assertEquals(3, row.column());
        assertNotNull(row.ordinal());
    }

    @Test
    void expandsDutyColumnsAndRetainsFormulaAnomaliesWithoutUsingTotals() throws Exception {
        byte[] bytes = workbook(book -> {
            var sheet = book.createSheet("值班人员");
            cells(sheet.createRow(0), "姓名", "班级", "第1次值班时长/min", "第2次值班时长/min", "值班总时长/min");
            var detail = sheet.createRow(1);
            cells(detail, "甲", "一班");
            detail.createCell(2).setCellValue(45);
            detail.createCell(3).setCellFormula("20+20");
            detail.createCell(4).setCellValue(1000);
        });
        var from = LocalDate.of(2025, 3, 1);
        var through = LocalDate.of(2025, 3, 31);
        var rows = ServiceImportWorkbook.read(bytes, "LEGACY_DUTY", from, through);
        assertEquals(2, rows.size());
        assertEquals(from, rows.get(0).from());
        assertEquals(through, rows.get(0).through());
        assertEquals("1", rows.get(0).ordinal());
        assertEquals(45, rows.get(0).minutes());
        assertEquals("2", rows.get(1).ordinal());
        assertNotNull(rows.get(1).invalid());
        assertNull(rows.get(1).minutes());
    }

    private static byte[] workbook(Consumer<XSSFWorkbook> fill) throws Exception {
        try (var book = new XSSFWorkbook(); var output = new ByteArrayOutputStream()) {
            fill.accept(book);
            book.write(output);
            return output.toByteArray();
        }
    }

    private static void cells(Row row, String... headers) {
        for (int i = 0; i < headers.length; i++) row.createCell(i).setCellValue(headers[i]);
    }
}
