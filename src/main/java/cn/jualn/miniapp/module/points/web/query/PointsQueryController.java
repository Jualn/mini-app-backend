package cn.jualn.miniapp.module.points.web.query;

import cn.jualn.miniapp.module.points.model.PointsPage.PageResult;

import cn.jualn.miniapp.module.points.service.entry.PointsQueryService;
import cn.jualn.miniapp.module.points.service.entry.PointsEntryClassification;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import static cn.jualn.miniapp.module.points.web.hours.ServiceHoursController.*;
import static cn.jualn.miniapp.module.points.web.PointsHttp.*;
import static cn.jualn.miniapp.module.points.model.ServiceHoursProtocol.date;

@RestController
@RequiredArgsConstructor
public class PointsQueryController {
    private static final String ME = MY_POINTS + "/plans";
    private final PointsQueryService points;
    private final PointsEntryClassification classification;

    @GetMapping(ME)
    ResponseEntity<PageResult<PointsQueryService.PlanSummary>> plans(@RequestParam(defaultValue = "50") int limit, @RequestParam(required = false) String cursor) {
        return ok(points.myPlans(user(), limit, cursor));
    }

    @GetMapping(ME + "/{planId}/summary")
    ResponseEntity<Map<String,Object>> summary(@PathVariable String planId, @RequestParam String from, @RequestParam String through) {
        return ok(points.summary(user(), planId, date(from, "from"), date(through, "through")));
    }

    @GetMapping(ME + "/{planId}/entries")
    ResponseEntity<PageResult<PointsQueryService.EntryDetail>> entries(@PathVariable String planId, @RequestParam String from, @RequestParam String through,
                               @RequestParam(required = false) String project, @RequestParam(defaultValue = "50") int limit,
                               @RequestParam(required = false) String cursor) {
        return ok(points.myEntries(user(), planId, date(from, "from"), date(through, "through"), project, limit, cursor));
    }

    @GetMapping(ME + "/{planId}/entries/{entryId}")
    ResponseEntity<PointsQueryService.EntryDetail> entry(@PathVariable String planId, @PathVariable String entryId) {
        return ok(points.myEntry(user(), planId, entryId));
    }

    @GetMapping(ADMIN_POINTS + "/entries")
    ResponseEntity<PageResult<PointsQueryService.EntryDetail>> adminEntries(@RequestParam String planId, @RequestParam String from, @RequestParam String through,
                                    @RequestParam(required = false) String state, @RequestParam(defaultValue = "50") int limit,
                                    @RequestParam(required = false) String cursor) {
        return ok(points.adminEntries(admin(), planId, date(from, "from"), date(through, "through"), state, limit, cursor));
    }
    @PostMapping(ADMIN_POINTS + "/entries/{entryId}/classification")
    ResponseEntity<JsonNode> classify(@PathVariable String entryId, @RequestHeader(KEY) String key,
                               @RequestBody JsonNode body) {
        return ok(classification.classify(admin(), entryId, key, body));
    }
}
