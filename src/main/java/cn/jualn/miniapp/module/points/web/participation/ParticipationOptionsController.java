package cn.jualn.miniapp.module.points.web.participation;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import static cn.jualn.miniapp.module.points.web.PointsHttp.*;

@RestController
@RequiredArgsConstructor
public class ParticipationOptionsController {
    private final cn.jualn.miniapp.module.points.service.participation.ParticipationOptions options;

    @GetMapping("/v1/admin/participation/options")
    ResponseEntity<Map<String,Object>> options(@RequestParam String dutyCode, @RequestParam String purpose,
            @RequestParam(required = false) String organizationId, @RequestParam(required = false) String activityId,
            @RequestParam(required = false) String category, @RequestParam(required = false) String q,
            @RequestParam(required = false) java.util.List<String> personIds,
            @RequestParam(required = false) String sessionId,
            @RequestParam(defaultValue = "50") int limit, @RequestParam(required = false) String cursor) {
        return ok(options.list(admin(), dutyCode, purpose, organizationId, activityId, category, q, sessionId, limit, cursor, personIds));
    }
}
