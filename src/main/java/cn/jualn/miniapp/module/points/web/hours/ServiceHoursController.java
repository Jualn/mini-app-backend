package cn.jualn.miniapp.module.points.web.hours;

import cn.jualn.miniapp.module.points.model.PointsPage.PageResult;
import cn.jualn.miniapp.module.points.model.PointsPersonLabel;


import cn.jualn.miniapp.module.points.service.hours.ServiceHoursService;
import cn.jualn.miniapp.module.points.service.hours.ServiceSchedule;
import cn.jualn.miniapp.module.points.service.hours.ServiceRecordQueries;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;


import static cn.jualn.miniapp.module.points.model.PointsCalendar.date;
import static cn.jualn.miniapp.module.points.web.PointsHttp.*;

@RestController
@RequiredArgsConstructor
public class ServiceHoursController {
    private static final String ITEMS = "/v1/admin/service-items";
    private static final String SESSIONS = "/v1/admin/service-sessions";
    private static final String ASSIGNMENTS = "/v1/users/me/service-assignments";
    private final ServiceHoursService service;
    private final ServiceSchedule schedule;
    private final ServiceRecordQueries records;

    @GetMapping(ITEMS)
    public ResponseEntity<cn.jualn.miniapp.module.points.model.PointsPage.PageResult<ServiceSchedule.ItemDetail>> items(@RequestParam(required = false) String organizationId,
                                   @RequestParam(required = false) String category,
                                   @RequestParam(required = false) String source,
                                   @RequestParam(defaultValue = "50") int limit,
                                   @RequestParam(required = false) String cursor) {
        return ok(schedule.items(admin(), organizationId, category, source, limit, cursor));
    }

    @PostMapping(ITEMS)
    public ResponseEntity<JsonNode> createItem(@RequestHeader(KEY) String key, @RequestBody JsonNode body) {
        var result = schedule.createItem(admin(), key, body);
        return created(ITEMS + "/" + result.get("itemId").asText(), result);
    }

    @GetMapping(ITEMS + "/{itemId}")
    public ResponseEntity<ServiceSchedule.ItemDetail> item(@PathVariable String itemId) {
        return ok(schedule.item(admin(), itemId));
    }

    @PostMapping(ITEMS + "/{itemId}:cancel")
    public ResponseEntity<JsonNode> cancelItem(@PathVariable String itemId, @RequestHeader(KEY) String key) {
        return ok(schedule.cancelItem(admin(), itemId, key));
    }

    @GetMapping(ITEMS + "/{itemId}/sessions")
    public ResponseEntity<Map<String,Object>> sessions(@PathVariable String itemId,
                                      @RequestParam(defaultValue = "50") int limit,
                                      @RequestParam(required = false) String cursor) {
        return ok(schedule.sessions(admin(), itemId, limit, cursor));
    }

    @PostMapping(ITEMS + "/{itemId}/sessions")
    public ResponseEntity<JsonNode> createSession(@PathVariable String itemId, @RequestHeader(KEY) String key,
                                           @RequestBody JsonNode body) {
        var result = schedule.createSession(admin(), itemId, key, body);
        return created(SESSIONS + "/" + result.get("sessionId").asText(), result);
    }

    @GetMapping(SESSIONS + "/{sessionId}")
    public ResponseEntity<Map<String,Object>> session(@PathVariable String sessionId) {
        return ok(schedule.session(admin(), sessionId));
    }

    @PostMapping(SESSIONS + "/{sessionId}:cancel")
    public ResponseEntity<JsonNode> cancelSession(@PathVariable String sessionId, @RequestHeader(KEY) String key) {
        return ok(schedule.cancelSession(admin(), sessionId, key));
    }

    @GetMapping(SESSIONS + "/{sessionId}/person-options")
    public ResponseEntity<PageResult<PointsPersonLabel>> personOptions(@PathVariable String sessionId,
                                           @RequestParam(required = false) String organizationId,
                                           @RequestParam(required = false) String developmentStageId,
                                           @RequestParam(required = false) String keyword,
                                           @RequestParam(defaultValue = "50") int limit,
                                           @RequestParam(required = false) String cursor) {
        return ok(service.personOptions(admin(), sessionId, organizationId, developmentStageId, keyword, limit, cursor));
    }

    @GetMapping(SESSIONS + "/{sessionId}/participants")
    public ResponseEntity<Map<String,Object>> participants(@PathVariable String sessionId,
                                          @RequestParam(defaultValue = "50") int limit,
                                          @RequestParam(required = false) String cursor,
                                          @RequestParam(required = false) String filter) {
        return ok(service.participants(admin(), sessionId, limit, cursor,filter));
    }

    @PostMapping(SESSIONS + "/{sessionId}/participants")
    public ResponseEntity<JsonNode> addParticipants(@PathVariable String sessionId, @RequestHeader(KEY) String key,
                                             @RequestBody JsonNode body) {
        return ok(service.addParticipants(admin(), sessionId, key, body));
    }

    @PostMapping(SESSIONS + "/{sessionId}/participants/{personId}:remove")
    public ResponseEntity<JsonNode> removeParticipant(@PathVariable String sessionId, @PathVariable String personId,
                                               @RequestHeader(KEY) String key, @RequestBody JsonNode body) {
        return ok(service.removeParticipant(admin(), sessionId, personId, key, body));
    }

    @PostMapping(SESSIONS + "/{sessionId}/participants:recognize")
    public ResponseEntity<JsonNode> recognize(@PathVariable String sessionId, @RequestHeader(KEY) String key,
                                       @RequestBody JsonNode body) {
        return ok(service.recognize(admin(), sessionId, key, body));
    }

    @PostMapping(SESSIONS + "/{sessionId}/records:register")
    public ResponseEntity<JsonNode> register(@PathVariable String sessionId, @RequestHeader(KEY) String key,
                                     @RequestBody JsonNode body) {
        return ok(service.register(admin(), sessionId, key, body));
    }

    @GetMapping(ASSIGNMENTS)
    public ResponseEntity<Map<String,Object>> assignments(@RequestParam(defaultValue = "50") int limit,
                                         @RequestParam(required = false) String cursor,
                                         @RequestParam(required = false) String schedule) {
        return ok(service.assignments(user(), limit, cursor, schedule));
    }

    @GetMapping(ASSIGNMENTS + "/{sessionId}")
    public ResponseEntity<Map<String,Object>> assignment(@PathVariable String sessionId) {
        return ok(service.assignment(user(), sessionId));
    }

    @PostMapping(ASSIGNMENTS + "/{sessionId}:check-in")
    public ResponseEntity<JsonNode> checkIn(@PathVariable String sessionId, @RequestHeader(KEY) String key,
                                             @RequestBody(required=false) JsonNode body) {
        return ok(service.check(user(), sessionId, key, false,body));
    }

    @PostMapping(ASSIGNMENTS + "/{sessionId}:check-out")
    public ResponseEntity<JsonNode> checkOut(@PathVariable String sessionId, @RequestHeader(KEY) String key,
                                             @RequestBody(required=false) JsonNode body) {
        return ok(service.check(user(), sessionId, key, true,body));
    }

    @PostMapping(ADMIN_POINTS + "/service-records")
    public ResponseEntity<JsonNode> standalone(@RequestHeader(KEY) String key, @RequestBody JsonNode body) {
        return ok(service.registerStandalone(admin(), key, body));
    }

    @GetMapping(ADMIN_POINTS + "/service-records")
    public ResponseEntity<PageResult<ServiceRecordQueries.ServiceRecordDetail>> adminRecords(@RequestParam(required = false) String organizationId,
                                          @RequestParam(required = false) String personId,
                                          @RequestParam(required = false) String itemId,
                                          @RequestParam(required = false) String sessionId,
                                          @RequestParam(required = false) String category,
                                          @RequestParam(required = false) String from,
                                          @RequestParam(required = false) String through,
                                          @RequestParam(required = false) String state,
                                          @RequestParam(defaultValue = "50") int limit,
                                          @RequestParam(required = false) String cursor) {
        return ok(records.records(admin(), true, organizationId, personId, sessionId, itemId, category,
                date(from, "from"), date(through, "through"), state, limit, cursor));
    }

    @GetMapping(ADMIN_POINTS + "/service-records/{recordId}")
    public ResponseEntity<ServiceRecordQueries.RecordHistory> record(@PathVariable String recordId) {
        return ok(records.recordHistory(admin(), true, recordId));
    }

    @PostMapping(ADMIN_POINTS + "/service-records/{recordId}/decisions")
    public ResponseEntity<JsonNode> change(@PathVariable String recordId, @RequestHeader(KEY) String key,
                                    @RequestBody JsonNode body) {
        return ok(service.changeRecord(admin(), recordId, key, body));
    }

    @GetMapping(ADMIN_POINTS + "/service-records/export")
    public ResponseEntity<byte[]> export(@RequestParam(required = false) String organizationId,
                                         @RequestParam(required = false) String personId,
                                         @RequestParam(required = false) String sessionId,
                                         @RequestParam(required = false) String category,
                                         @RequestParam(required = false) String from,
                                         @RequestParam(required = false) String through) {
        return workbook("service-records.xlsx", records.exportRecords(admin(), organizationId, personId, sessionId,
                category, date(from, "from"), date(through, "through"), null));
    }

    @GetMapping(MY_POINTS + "/service-records")
    public ResponseEntity<PageResult<ServiceRecordQueries.ServiceRecordDetail>> myRecords(@RequestParam(required = false) String category,
                                       @RequestParam(required = false) String from,
                                       @RequestParam(required = false) String through,
                                       @RequestParam(defaultValue = "50") int limit,
                                       @RequestParam(required = false) String cursor) {
        return ok(records.records(user(), false, null, null, null, category, date(from, "from"),
                date(through, "through"), null, limit, cursor));
    }

    @GetMapping(MY_POINTS + "/service-records/{recordId}")
    public ResponseEntity<ServiceRecordQueries.RecordHistory> myRecord(@PathVariable String recordId) {
        return ok(records.recordHistory(user(), false, recordId));
    }

}
