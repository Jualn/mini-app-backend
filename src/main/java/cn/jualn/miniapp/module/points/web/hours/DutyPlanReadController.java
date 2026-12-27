package cn.jualn.miniapp.module.points.web.hours;

import cn.jualn.miniapp.module.points.service.hours.DutyPlanReadQueries;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
import static cn.jualn.miniapp.module.points.web.PointsHttp.*;

@RestController
@RequiredArgsConstructor
public class DutyPlanReadController {
    private final DutyPlanReadQueries service;

    @GetMapping("/v1/admin/duty-plans/{planId}/people/{personId}/occurrences")
    public ResponseEntity<Map<String,Object>> person(@PathVariable String planId,@PathVariable String personId,
            @RequestParam(required=false) String from,@RequestParam(required=false) String through,
            @RequestParam(required=false) String participationState,@RequestParam(required=false) String attendanceIssue,
            @RequestParam(defaultValue="50") int limit,@RequestParam(required=false) String cursor) {
        return ok(service.personOccurrences(admin(),planId,personId,from,through,participationState,attendanceIssue,limit,cursor));
    }

    @GetMapping("/v1/admin/duty-occurrences")
    public ResponseEntity<Map<String,Object>> cross(@RequestParam String organizationId,
            @RequestParam(required=false) String planId,@RequestParam String from,@RequestParam String through,
            @RequestParam(required=false) String personId,@RequestParam(required=false) String recognitionStatus,
            @RequestParam(required=false) String status,@RequestParam(defaultValue="false") boolean includeAttendanceSummary,
            @RequestParam(defaultValue="50") int limit,@RequestParam(required=false) String cursor) {
        return ok(service.crossOccurrences(admin(),organizationId,planId,from,through,personId,recognitionStatus,status,
                includeAttendanceSummary,limit,cursor));
    }

    @GetMapping("/v1/admin/duty-plans/{planId}/changes")
    public ResponseEntity<Map<String,Object>> history(@PathVariable String planId,
            @RequestParam(defaultValue="50") int limit,@RequestParam(required=false) String cursor) {
        return ok(service.changes(admin(),planId,limit,cursor));
    }
}
