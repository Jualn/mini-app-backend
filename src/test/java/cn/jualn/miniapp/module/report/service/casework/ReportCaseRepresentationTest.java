package cn.jualn.miniapp.module.report.service.casework;

import cn.jualn.miniapp.config.JacksonConfig;
import cn.jualn.miniapp.module.content.web.AdminContentActionRequest;
import cn.jualn.miniapp.module.report.model.ReportReason;
import cn.jualn.miniapp.module.report.web.casework.AdminReportCaseConverter;
import cn.jualn.miniapp.module.report.web.casework.AdminReportCaseDecisionRequest;
import cn.jualn.miniapp.module.report.web.personal.ReportCreateRequest;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.Validation;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

import static org.junit.jupiter.api.Assertions.*;

class ReportCaseRepresentationTest {
    @Test
    void managementHistoryAndLegacyAuditKeepTheirDistinctWireFormats() throws Exception {
        var time = LocalDateTime.of(2026, 11, 7, 10, 5, 42);
        var item = new ReportCaseItem();
        item.setTargetType("comment");
        item.setTargetId(31L);
        item.setStatus("violation");
        item.setHandleRemark("已核实举报");
        item.setReasons(List.of(new ReportCaseItem.ReasonGroup(ReportReason.FALSE_INFO, 2L)));
        var resolution = new ResolutionHistoryEntry(57L, 9L, time, "violation", "NONE",
                "UPHELD_RETAINED", "已核实举报", List.of("3", "5"));
        var detail = new ReportCaseDetail(item, "管理证据", null,
                new ReportCaseDetail.Author("作者", "作", "正常", time),
                List.of(new ReportCaseDetail.Evidence(3L, "举报人", 19L, "虚假信息", null, time)),
                List.of(), List.of(resolution), new ReportCaseDetail.PreviousHandling(9L, time));

        var mapper = new JacksonConfig().objectMapper(new Jackson2ObjectMapperBuilder());
        JsonNode response = mapper.valueToTree(new AdminReportCaseConverter().toDetail(detail));
        assertEquals("comment:31", response.path("caseId").asText());
        assertEquals("", response.path("authorId").asText());
        assertEquals("false-info", response.at("/reasons/0/code").asText());
        assertEquals("虚假信息", response.at("/reasons/0/label").asText());
        assertEquals("19", response.at("/evidence/0/reporterId").asText());
        assertEquals("最近结论：内容违规 · 已核实举报", response.path("previousAuditLabel").asText());
        assertEquals("管理员 #9 · 已核实举报", response.at("/relatedAudit/0/detail").asText());
        assertEquals("2026-11-07 10:05:42", response.at("/relatedAudit/0/createdAt").asText());
        assertEquals("2026-11-07T10:05:42+08:00", response.at("/resolutions/0/resolvedAt").asText());
        assertEquals(mapper.readTree("[\"3\",\"5\"]"), response.at("/resolutions/0/reportIds"));
        assertFalse(response.path("author").has("publishedCount"));
        assertFalse(response.path("author").has("rejectedCount"));
        assertFalse(response.has("growthRecord"));
        assertFalse(response.has("growthMedia"));
        assertFalse(response.has("handleRemark"));
        assertFalse(response.has("latestReportId"));
    }

    @Test
    void decisionLimitsCountUnicodeCodePointsWithoutExpandingOtherRequestFields() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            var request = new AdminReportCaseDecisionRequest();
            request.setDecision("normal");
            for (int size : List.of(4, 255)) {
                String text = "核实" + "😀".repeat(size - 2);
                request.setRemark(text);
                assertTrue(validator.validate(request).isEmpty());
                assertEquals(text, new AdminReportCaseConverter().toCommand(8L, "post", 2L, request).getRemark());
            }
            for (String text : List.of("😀😀😀", "中".repeat(256), "😀".repeat(256), "中".repeat(500),
                    " " + "中".repeat(255), "    ", "核实情况\uD800")) {
                request.setRemark(text);
                assertFalse(validator.validateProperty(request, "remark").isEmpty());
            }
            request.setRemark("  中   ");
            assertTrue(validator.validate(request).isEmpty());
            assertEquals("中", new AdminReportCaseConverter().toCommand(8L, "post", 2L, request).getRemark());
            var action = new AdminContentActionRequest();
            var personal = new ReportCreateRequest();
            for (int size : List.of(255, 256)) {
                action.setReason("中".repeat(size));
                personal.setRemark("中".repeat(size));
                assertEquals(size == 255, validator.validateProperty(action, "reason").isEmpty());
                assertEquals(size == 255, validator.validateProperty(personal, "remark").isEmpty());
            }
        }
    }

    @Test
    void historicalResolutionStillReturnsFiveHundredCodePointsUnchanged() {
        LocalDateTime time = LocalDateTime.of(2026, 11, 7, 10, 5);
        String historicalRemark = "核实" + "😀".repeat(498);
        String caseRemark = "核实" + "😀".repeat(253);
        var item = new ReportCaseItem();
        item.setTargetType("post");
        item.setTargetId(41L);
        item.setReasons(List.of());
        item.setStatus("normal");
        item.setHandleRemark(caseRemark);
        var entry = new ResolutionHistoryEntry(51L, Long.MAX_VALUE, time, "normal", "NONE",
                "NOT_UPHELD", historicalRemark, List.of("3", "5"));
        var detail = new ReportCaseDetail(item, "证据", null,
                new ReportCaseDetail.Author("作者", "作", "正常", time),
                List.of(), List.of(), List.of(entry), new ReportCaseDetail.PreviousHandling(Long.MAX_VALUE, time));

        var response = new AdminReportCaseConverter().toDetail(detail);
        assertEquals(historicalRemark, response.getResolutions().get(0).remark());
        assertEquals("最近结论：内容正常 · " + caseRemark, response.getPreviousAuditLabel());
        var audit = response.getRelatedAudit().get(0);
        assertEquals("举报案件结论：内容正常", audit.title());
        assertEquals("管理员 #" + Long.MAX_VALUE + " · " + caseRemark, audit.detail());
        for (String value : List.of(response.getPreviousAuditLabel(), audit.title(), audit.detail())) {
            assertTrue(value.codePointCount(0, value.length()) <= 512);
        }
    }
}
