package cn.jualn.miniapp.module.points.controller;

import cn.jualn.miniapp.module.points.service.hours.PointsQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import static cn.jualn.miniapp.module.points.controller.ServiceHoursController.*;
import static cn.jualn.miniapp.module.points.service.hours.ServiceHoursProtocol.date;

@RestController
@RequiredArgsConstructor
public class PointsQueryController {
    private static final String ME = MY_POINTS + "/plans";
    private final PointsQueryService points;

    @GetMapping(ME)
    ResponseEntity<?> plans(@RequestParam(defaultValue = "50") int limit, @RequestParam(required = false) String cursor) {
        return ok(points.myPlans(user(), limit, cursor));
    }

    @GetMapping(ME + "/{planId}/summary")
    ResponseEntity<?> summary(@PathVariable String planId, @RequestParam String from, @RequestParam String through) {
        return ok(points.summary(user(), planId, date(from, "from"), date(through, "through")));
    }

    @GetMapping(ME + "/{planId}/entries")
    ResponseEntity<?> entries(@PathVariable String planId, @RequestParam String from, @RequestParam String through,
                               @RequestParam(required = false) String project, @RequestParam(defaultValue = "50") int limit,
                               @RequestParam(required = false) String cursor) {
        return ok(points.myEntries(user(), planId, date(from, "from"), date(through, "through"), project, limit, cursor));
    }

    @GetMapping(ME + "/{planId}/entries/{entryId}")
    ResponseEntity<?> entry(@PathVariable String planId, @PathVariable String entryId) {
        return ok(points.myEntry(user(), planId, entryId));
    }

    @GetMapping(ADMIN_POINTS + "/entries")
    ResponseEntity<?> adminEntries(@RequestParam String planId, @RequestParam String from, @RequestParam String through,
                                    @RequestParam(required = false) String state, @RequestParam(defaultValue = "50") int limit,
                                    @RequestParam(required = false) String cursor) {
        return ok(points.adminEntries(admin(), planId, date(from, "from"), date(through, "through"), state, limit, cursor));
    }
    @PostMapping(ADMIN_POINTS + "/entries/{entryId}/classification")
    ResponseEntity<?> classify(@PathVariable String entryId, @RequestHeader(KEY) String key,
                               @RequestBody com.fasterxml.jackson.databind.JsonNode body) {
        return ok(points.classify(admin(), entryId, key, body));
    }
}
