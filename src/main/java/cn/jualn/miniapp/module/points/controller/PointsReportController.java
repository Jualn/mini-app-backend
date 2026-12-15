package cn.jualn.miniapp.module.points.controller;

import cn.jualn.miniapp.module.points.service.hours.PointsReports;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import static cn.jualn.miniapp.module.points.controller.ServiceHoursController.*;
import static cn.jualn.miniapp.module.points.service.hours.ServiceHoursProtocol.date;

@RestController
@RequiredArgsConstructor
class PointsReportController {
    private static final String REPORTS = ADMIN_POINTS + "/reports";
    private final PointsReports reports;
    private final cn.jualn.miniapp.module.points.service.hours.ParticipationOptions options;

    @GetMapping("/v1/admin/participation/options")
    ResponseEntity<?> options(@RequestParam String dutyCode, @RequestParam String purpose,
            @RequestParam(required = false) String organizationId, @RequestParam(required = false) String activityId,
            @RequestParam(required = false) String category, @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "50") int limit, @RequestParam(required = false) String cursor) {
        return ok(options.list(admin(), dutyCode, purpose, organizationId, activityId, category, q, limit, cursor));
    }
    private final cn.jualn.miniapp.module.points.service.hours.ServiceCreditChanges credits;

    @PostMapping(ADMIN_POINTS + "/service-items/{itemId}/credit/previews")
    ResponseEntity<?> previewCredit(@PathVariable String itemId, @RequestHeader(KEY) String key, @RequestBody JsonNode body) {
        return ok(credits.change(admin(), itemId, key, body, false));
    }

    @PostMapping(ADMIN_POINTS + "/service-items/{itemId}/credit/commit")
    ResponseEntity<?> applyCredit(@PathVariable String itemId, @RequestHeader(KEY) String key, @RequestBody JsonNode body) {
        return ok(credits.change(admin(), itemId, key, body, true));
    }

    @GetMapping(ADMIN_POINTS + "/service-organization-options")
    ResponseEntity<?> organizations(@RequestParam String dutyCode,
                                    @RequestParam(defaultValue = "50") int limit,
                                    @RequestParam(required = false) String cursor) {
        return ok(reports.organizations(admin(), dutyCode, limit, cursor));
    }

    @GetMapping(ADMIN_POINTS + "/report-person-options")
    ResponseEntity<?> candidates(@RequestParam String planId, @RequestParam String organizationId, @RequestParam String recordBasis,
                                  @RequestParam String rosterBasis, @RequestParam String from,
                                  @RequestParam String through, @RequestParam(required = false) String keyword,
                                  @RequestParam(defaultValue = "50") int limit,
                                  @RequestParam(required = false) String cursor) {
        return ok(reports.candidates(admin(), planId, organizationId, recordBasis, rosterBasis, date(from, "from"),
                date(through, "through"), keyword, limit, cursor));
    }

    @GetMapping(ADMIN_POINTS + "/report-templates")
    ResponseEntity<?> templates(@RequestParam String organizationId, @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "50") int limit, @RequestParam(required = false) String cursor) {
        return ok(reports.templates(admin(), organizationId, q, limit, cursor));
    }

    @PostMapping(ADMIN_POINTS + "/report-templates")
    ResponseEntity<?> template(@RequestHeader(KEY) String key, @RequestBody JsonNode body) {
        var response = reports.saveTemplate(admin(), null, key, body);
        return created(ADMIN_POINTS + "/report-templates/" + response.path("templateId").asText(), response);
    }

    @PostMapping(ADMIN_POINTS + "/report-templates/{templateId}")
    ResponseEntity<?> revise(@PathVariable String templateId, @RequestHeader(KEY) String key, @RequestBody JsonNode body) {
        return ok(reports.saveTemplate(admin(), templateId, key, body));
    }

    @PostMapping(REPORTS)
    ResponseEntity<?> create(@RequestHeader(KEY) String key, @RequestBody JsonNode body) {
        var response = reports.create(admin(), key, body);
        return created(REPORTS + "/" + response.path("reportId").asText(), response);
    }

    @GetMapping(REPORTS + "/{reportId}")
    ResponseEntity<?> get(@PathVariable String reportId) {
        return ok(reports.get(admin(), reportId));
    }

    @GetMapping(REPORTS + "/{reportId}/rows")
    ResponseEntity<?> rows(@PathVariable String reportId, @RequestParam(defaultValue = "50") int limit,
                            @RequestParam(required = false) String cursor) {
        return ok(reports.rows(admin(), reportId, limit, cursor));
    }

    @GetMapping(REPORTS + "/{reportId}/export")
    ResponseEntity<byte[]> export(@PathVariable String reportId) {
        return workbook("points-report.xlsx", reports.export(admin(), reportId));
    }
}
