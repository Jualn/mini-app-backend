package cn.jualn.miniapp.module.points.web.plan;

import cn.jualn.miniapp.module.points.service.plan.PointsPlanService;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import static cn.jualn.miniapp.module.points.web.PointsHttp.*;

@RestController
@RequiredArgsConstructor
public class PointsPlanController {
    private static final String PLANS = ADMIN_POINTS + "/plans";
    private final PointsPlanService plans;

    @GetMapping(PLANS)
    ResponseEntity<java.util.Map<String,Object>> plans(@RequestParam(required = false) String organizationId,
                             @RequestParam(defaultValue = "50") int limit, @RequestParam(required = false) String cursor) {
        return ok(plans.list(admin(), organizationId, limit, cursor));
    }

    @PostMapping(PLANS)
    ResponseEntity<JsonNode> create(@RequestHeader(KEY) String key, @RequestBody JsonNode body) {
        var result = plans.create(admin(), key, body);
        return created(PLANS + "/" + result.get("planId").asText(), result);
    }

    @GetMapping(PLANS + "/{planId}")
    ResponseEntity<java.util.Map<String,Object>> plan(@PathVariable String planId) {
        return ok(plans.get(admin(), planId));
    }

    @PostMapping(PLANS + "/{planId}:retire")
    ResponseEntity<JsonNode> retire(@PathVariable String planId, @RequestHeader(KEY) String key) {
        return ok(plans.retire(admin(), planId, key));
    }

    @GetMapping(PLANS + "/{planId}/revisions")
    ResponseEntity<java.util.Map<String,Object>> revisions(@PathVariable String planId, @RequestParam(defaultValue = "50") int limit,
                                 @RequestParam(required = false) String cursor) {
        return ok(plans.revisions(admin(), planId, limit, cursor));
    }

    @PostMapping(PLANS + "/{planId}/revisions")
    ResponseEntity<JsonNode> publish(@PathVariable String planId, @RequestHeader(KEY) String key, @RequestBody JsonNode body) {
        var result = plans.publish(admin(), planId, key, body);
        return created(PLANS + "/" + planId + "/revisions/" + result.get("revisionId").asText(), result);
    }

    @GetMapping(PLANS + "/{planId}/revisions/{revisionId}")
    ResponseEntity<java.util.Map<String,Object>> revision(@PathVariable String planId, @PathVariable String revisionId) {
        return ok(plans.revision(admin(), planId, revisionId));
    }
}
