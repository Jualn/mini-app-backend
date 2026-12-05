package cn.jualn.miniapp.module.points.controller;

import cn.jualn.miniapp.module.points.service.hours.ServiceHoursReports;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import static cn.jualn.miniapp.module.points.controller.ServiceHoursController.*;
import static cn.jualn.miniapp.module.points.service.hours.ServiceHoursProtocol.date;

@RestController
@RequiredArgsConstructor
class ServiceHoursReportController {
    private static final String REPORTS = ADMIN_POINTS + "/service-reports";
    private final ServiceHoursReports reports;

    @GetMapping(ADMIN_POINTS + "/service-organization-options")
    ResponseEntity<?> organizations(@RequestParam String dutyCode,
                                    @RequestParam(defaultValue = "50") int limit,
                                    @RequestParam(required = false) String cursor) {
        return ok(reports.organizations(admin(), dutyCode, limit, cursor));
    }

    @GetMapping(ADMIN_POINTS + "/service-report-person-options")
    ResponseEntity<?> candidates(@RequestParam String organizationId, @RequestParam String recordBasis,
                                  @RequestParam String rosterBasis, @RequestParam String from,
                                  @RequestParam String through, @RequestParam(required = false) String keyword,
                                  @RequestParam(defaultValue = "50") int limit,
                                  @RequestParam(required = false) String cursor) {
        return ok(reports.candidates(admin(), organizationId, recordBasis, rosterBasis, date(from, "from"),
                date(through, "through"), keyword, limit, cursor));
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
        return workbook("service-points-report.xlsx", reports.export(admin(), reportId));
    }
}
