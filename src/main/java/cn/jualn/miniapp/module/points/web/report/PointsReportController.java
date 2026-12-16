package cn.jualn.miniapp.module.points.web.report;

import cn.jualn.miniapp.module.points.service.report.PointsReports;
import cn.jualn.miniapp.module.points.model.PointsPage.PageResult;
import cn.jualn.miniapp.module.points.model.PointsPersonLabel;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import static cn.jualn.miniapp.module.points.web.PointsHttp.*;
import static cn.jualn.miniapp.module.points.model.PointsCalendar.date;

@RestController
@RequiredArgsConstructor
public class PointsReportController {
    private static final String REPORTS = ADMIN_POINTS + "/reports";
    private final PointsReports reports;
    @GetMapping(ADMIN_POINTS + "/service-organization-options")
    ResponseEntity<PageResult<PointsReports.OrganizationOption>> organizations(@RequestParam String dutyCode,
                                    @RequestParam(defaultValue = "50") int limit,
                                    @RequestParam(required = false) String cursor) {
        return ok(reports.organizations(admin(), dutyCode, limit, cursor));
    }

    @GetMapping(ADMIN_POINTS + "/report-person-options")
    ResponseEntity<PageResult<PointsPersonLabel>> candidates(@RequestParam String planId, @RequestParam String organizationId, @RequestParam String recordBasis,
                                  @RequestParam String rosterBasis, @RequestParam String from,
                                  @RequestParam String through, @RequestParam(required = false) String keyword,
                                  @RequestParam(defaultValue = "50") int limit,
                                  @RequestParam(required = false) String cursor) {
        return ok(reports.candidates(admin(), planId, organizationId, recordBasis, rosterBasis, date(from, "from"),
                date(through, "through"), keyword, limit, cursor));
    }

    @GetMapping(ADMIN_POINTS + "/report-templates")
    ResponseEntity<PageResult<PointsReports.ReportTemplate>> templates(@RequestParam String organizationId, @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "50") int limit, @RequestParam(required = false) String cursor) {
        return ok(reports.templates(admin(), organizationId, q, limit, cursor));
    }

    @PostMapping(ADMIN_POINTS + "/report-templates")
    ResponseEntity<JsonNode> template(@RequestHeader(KEY) String key, @RequestBody JsonNode body) {
        var response = reports.saveTemplate(admin(), null, key, body);
        return created(ADMIN_POINTS + "/report-templates/" + response.path("templateId").asText(), response);
    }

    @PostMapping(ADMIN_POINTS + "/report-templates/{templateId}")
    ResponseEntity<JsonNode> revise(@PathVariable String templateId, @RequestHeader(KEY) String key, @RequestBody JsonNode body) {
        return ok(reports.saveTemplate(admin(), templateId, key, body));
    }

    @PostMapping(REPORTS)
    ResponseEntity<JsonNode> create(@RequestHeader(KEY) String key, @RequestBody JsonNode body) {
        var response = reports.create(admin(), key, body);
        return created(REPORTS + "/" + response.path("reportId").asText(), response);
    }

    @GetMapping(REPORTS + "/{reportId}")
    ResponseEntity<Map<String,Object>> get(@PathVariable String reportId) {
        return ok(reports.get(admin(), reportId));
    }

    @GetMapping(REPORTS + "/{reportId}/rows")
    ResponseEntity<PageResult<Map<String,Object>>> rows(@PathVariable String reportId, @RequestParam(defaultValue = "50") int limit,
                            @RequestParam(required = false) String cursor) {
        return ok(reports.rows(admin(), reportId, limit, cursor));
    }

    @GetMapping(REPORTS + "/{reportId}/export")
    ResponseEntity<byte[]> export(@PathVariable String reportId) {
        return workbook("points-report.xlsx", reports.export(admin(), reportId));
    }
}
