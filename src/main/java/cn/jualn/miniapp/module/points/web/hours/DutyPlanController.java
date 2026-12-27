package cn.jualn.miniapp.module.points.web.hours;

import cn.jualn.miniapp.module.points.service.hours.DutyPlans;
import cn.jualn.miniapp.module.points.service.hours.DutyPlanReadQueries;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
import static cn.jualn.miniapp.module.points.web.PointsHttp.*;

@RestController
@RequiredArgsConstructor
public class DutyPlanController {
    private static final String PLANS="/v1/admin/duty-plans";
    private final DutyPlans service;
    private final DutyPlanReadQueries reads;
    @GetMapping(PLANS)
    public ResponseEntity<Map<String,Object>> list(@RequestParam(required=false) String organizationId,
        @RequestParam(required=false) String status,@RequestParam(required=false) String keyword,
        @RequestParam(defaultValue="50") int limit,@RequestParam(required=false) String cursor) {
        return ok(service.list(admin(),organizationId,status,keyword,limit,cursor));
    }
    @PostMapping(PLANS)
    public ResponseEntity<JsonNode> create(@RequestHeader(KEY) String key,@RequestBody JsonNode body) {
        var result=service.create(admin(),key,body);
        return created(PLANS+"/"+result.path("planId").asText(),result);
    }
    @GetMapping(PLANS+"/{planId}")
    public ResponseEntity<Map<String,Object>> get(@PathVariable String planId) { return ok(service.get(admin(),planId)); }
    @GetMapping(PLANS+"/{planId}/occurrences")
    public ResponseEntity<Map<String,Object>> occurrences(@PathVariable String planId,
        @RequestParam(required=false) String from,@RequestParam(required=false) String through,
        @RequestParam(required=false) String recognitionStatus,@RequestParam(defaultValue="false") boolean includeAttendanceSummary,
        @RequestParam(defaultValue="50") int limit,@RequestParam(required=false) String cursor) {
        long actor=admin();
        return ok(includeAttendanceSummary?reads.planOccurrences(actor,planId,from,through,recognitionStatus,limit,cursor):
                service.occurrences(actor,planId,from,through,recognitionStatus,limit,cursor));
    }
    @GetMapping(PLANS+"/{planId}/workloads")
    public ResponseEntity<Map<String,Object>> workloads(@PathVariable String planId,
        @RequestParam(required=false) String from,@RequestParam(required=false) String through,
        @RequestParam(required=false) String keyword,@RequestParam(required=false) String sort,
        @RequestParam(defaultValue="50") int limit,@RequestParam(required=false) String cursor) {
        return ok(service.workloads(admin(),planId,from,through,keyword,sort,limit,cursor));
    }
    @GetMapping(PLANS+"/{planId}/recognition-summary")
    public ResponseEntity<Map<String,Object>> recognitionSummary(@PathVariable String planId,
        @RequestParam(required=false) String from,@RequestParam(required=false) String through) {
        return ok(service.recognitionSummary(admin(),planId,from,through));
    }
    @GetMapping("/v1/admin/duty-plan-person-options")
    public ResponseEntity<Object> options(@RequestParam String organizationId,@RequestParam(required=false) String keyword,
        @RequestParam(defaultValue="50") int limit,@RequestParam(required=false) String cursor) {
        return ok(service.options(admin(),organizationId,keyword,limit,cursor));
    }
    @PostMapping("/v1/admin/duty-schedule-conflicts:check")
    public ResponseEntity<Map<String,Object>> checkConflicts(@RequestBody JsonNode body) {
        return ok(service.checkConflicts(admin(),body));
    }
    @PostMapping(PLANS+"/{planId}/change-preview")
    public ResponseEntity<JsonNode> preview(@PathVariable String planId,@RequestHeader(KEY) String key,@RequestBody JsonNode body) {
        return ok(service.preview(admin(),planId,key,body));
    }
    @PostMapping(PLANS+"/{planId}/changes")
    public ResponseEntity<JsonNode> apply(@PathVariable String planId,@RequestHeader(KEY) String key,@RequestBody JsonNode body) {
        return ok(service.apply(admin(),planId,key,body));
    }
}
