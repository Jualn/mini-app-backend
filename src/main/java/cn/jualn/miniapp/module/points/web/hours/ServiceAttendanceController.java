package cn.jualn.miniapp.module.points.web.hours;

import cn.jualn.miniapp.module.points.service.hours.ServiceAttendance;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
import static cn.jualn.miniapp.module.points.web.PointsHttp.*;

@RestController
@RequiredArgsConstructor
public class ServiceAttendanceController {
    private static final String SITES = "/v1/users/me/attendance-sessions";
    private final ServiceAttendance attendance;

    @GetMapping(SITES)
    public ResponseEntity<Map<String,Object>> list(@RequestParam(defaultValue="50") int limit,
                                                   @RequestParam(required=false) String cursor) {
        return ok(attendance.sites(user(),limit,cursor));
    }

    @GetMapping(SITES+"/{sessionId}")
    public ResponseEntity<Map<String,Object>> detail(@PathVariable String sessionId,@RequestParam(defaultValue="50") int limit,
                                                     @RequestParam(required=false) String cursor) {
        return ok(attendance.detail(user(),sessionId,limit,cursor));
    }

    @PostMapping(SITES+"/{sessionId}/codes")
    public ResponseEntity<Map<String,Object>> issue(@PathVariable String sessionId,@RequestBody JsonNode body) {
        return ResponseEntity.status(201).cacheControl(CacheControl.noStore()).body(attendance.issue(user(),sessionId,body));
    }

    @DeleteMapping(SITES+"/{sessionId}/codes")
    public ResponseEntity<Void> close(@PathVariable String sessionId) {
        attendance.close(user(),sessionId);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }
}
