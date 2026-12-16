package cn.jualn.miniapp.module.report.service.casework;

import cn.jualn.miniapp.config.JacksonConfig;
import cn.jualn.miniapp.module.report.model.ReportReason;
import cn.jualn.miniapp.module.report.web.casework.AdminReportCaseConverter;
import com.fasterxml.jackson.databind.JsonNode;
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
                new ReportCaseDetail.Author("作者", "作", "正常", time, 3L, 0L),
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
        assertFalse(response.has("growthRecord"));
        assertFalse(response.has("growthMedia"));
        assertFalse(response.has("handleRemark"));
        assertFalse(response.has("latestReportId"));
    }
}
