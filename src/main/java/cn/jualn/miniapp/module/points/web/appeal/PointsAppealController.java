package cn.jualn.miniapp.module.points.web.appeal;

import java.util.Map;

import cn.jualn.miniapp.module.points.model.PointsPage.PageResult;

import cn.jualn.miniapp.module.points.service.appeal.PointsAppeals;
import cn.jualn.miniapp.module.points.web.material.PointFileVO;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import static cn.jualn.miniapp.module.points.web.hours.ServiceHoursController.*;
import static cn.jualn.miniapp.module.points.web.PointsHttp.*;

@RestController
@RequiredArgsConstructor
public class PointsAppealController {
    private final PointsAppeals appeals;

    @GetMapping(MY_POINTS + "/appeals")
    ResponseEntity<PageResult<PointsAppeals.PersonalAppeal>> mine(@RequestParam(defaultValue = "50") int limit, @RequestParam(required = false) String cursor) {
        return ok(appeals.mine(user(), limit, cursor));
    }

    @PostMapping(MY_POINTS + "/appeals")
    ResponseEntity<?> create(@RequestHeader(KEY) String key, @RequestBody JsonNode body) {
        var response = appeals.create(user(), key, body);
        return created(MY_POINTS + "/appeals/" + response.path("appealId").asText(), response);
    }

    @GetMapping(MY_POINTS + "/appeals/{appealId}")
    ResponseEntity<PointsAppeals.PersonalAppeal> mine(@PathVariable String appealId) {
        return ok(appeals.myAppeal(user(), appealId));
    }

    @GetMapping(ADMIN_POINTS + "/appeals")
    ResponseEntity<PageResult<PointsAppeals.ManagedAppeal>> list(@RequestParam String organizationId, @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "50") int limit, @RequestParam(required = false) String cursor) {
        return ok(appeals.list(admin(), organizationId, status, limit, cursor));
    }

    @GetMapping(ADMIN_POINTS + "/appeals/{appealId}")
    ResponseEntity<PointsAppeals.ManagedAppeal> get(@PathVariable String appealId) {
        return ok(appeals.get(admin(), appealId));
    }

    @GetMapping(ADMIN_POINTS + "/appeals/{appealId}/files/{fileId}/access")
    ResponseEntity<?> file(@PathVariable String appealId, @PathVariable String fileId) {
        return ok(PointFileVO.access(appeals.file(admin(), appealId, fileId)));
    }

    @PostMapping(ADMIN_POINTS + "/appeals/{appealId}/decisions")
    ResponseEntity<?> decide(@PathVariable String appealId, @RequestHeader(KEY) String key, @RequestBody JsonNode body) {
        return ok(appeals.decide(admin(), appealId, key, body));
    }
}
