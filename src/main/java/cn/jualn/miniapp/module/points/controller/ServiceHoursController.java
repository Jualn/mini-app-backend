package cn.jualn.miniapp.module.points.controller;

import cn.jualn.miniapp.module.points.service.hours.ServiceHoursService;
import cn.jualn.miniapp.common.constant.UserContext;
import cn.jualn.miniapp.common.exception.BusinessException;
import cn.jualn.miniapp.common.result.ResultCode;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

import static cn.jualn.miniapp.module.points.service.hours.ServiceHoursProtocol.date;

@RestController
@RequiredArgsConstructor
public class ServiceHoursController {
    static final String ITEMS = "/v1/admin/service-items";
    static final String SESSIONS = "/v1/admin/service-sessions";
    static final String ASSIGNMENTS = "/v1/users/me/service-assignments";
    static final String ADMIN_POINTS = "/v1/admin/points";
    static final String MY_POINTS = "/v1/users/me/points";
    static final String KEY = "Idempotency-Key";
    private final ServiceHoursService service;

    @GetMapping(ITEMS)
    public ResponseEntity<?> items(@RequestParam(required = false) String organizationId,
                                   @RequestParam(required = false) String category,
                                   @RequestParam(defaultValue = "50") int limit,
                                   @RequestParam(required = false) String cursor) {
        return ok(service.items(admin(), organizationId, category, limit, cursor));
    }

    @PostMapping(ITEMS)
    public ResponseEntity<?> createItem(@RequestHeader(KEY) String key, @RequestBody JsonNode body) {
        var result = service.createItem(admin(), key, body);
        return created(ITEMS + "/" + result.get("itemId").asText(), result);
    }

    @GetMapping(ITEMS + "/{itemId}")
    public ResponseEntity<?> item(@PathVariable String itemId) {
        return ok(service.item(admin(), itemId));
    }

    @PostMapping(ITEMS + "/{itemId}:cancel")
    public ResponseEntity<?> cancelItem(@PathVariable String itemId, @RequestHeader(KEY) String key) {
        return ok(service.cancelItem(admin(), itemId, key));
    }

    @GetMapping(ITEMS + "/{itemId}/sessions")
    public ResponseEntity<?> sessions(@PathVariable String itemId,
                                      @RequestParam(defaultValue = "50") int limit,
                                      @RequestParam(required = false) String cursor) {
        return ok(service.sessions(admin(), itemId, limit, cursor));
    }

    @PostMapping(ITEMS + "/{itemId}/sessions")
    public ResponseEntity<?> createSession(@PathVariable String itemId, @RequestHeader(KEY) String key,
                                           @RequestBody JsonNode body) {
        var result = service.createSession(admin(), itemId, key, body);
        return created(SESSIONS + "/" + result.get("sessionId").asText(), result);
    }

    @GetMapping(SESSIONS + "/{sessionId}")
    public ResponseEntity<?> session(@PathVariable String sessionId) {
        return ok(service.session(admin(), sessionId));
    }

    @PostMapping(SESSIONS + "/{sessionId}:cancel")
    public ResponseEntity<?> cancelSession(@PathVariable String sessionId, @RequestHeader(KEY) String key) {
        return ok(service.cancelSession(admin(), sessionId, key));
    }

    @GetMapping(SESSIONS + "/{sessionId}/person-options")
    public ResponseEntity<?> personOptions(@PathVariable String sessionId,
                                           @RequestParam(required = false) String organizationId,
                                           @RequestParam(required = false) String developmentStageId,
                                           @RequestParam(required = false) String keyword,
                                           @RequestParam(defaultValue = "50") int limit,
                                           @RequestParam(required = false) String cursor) {
        return ok(service.personOptions(admin(), sessionId, organizationId, developmentStageId, keyword, limit, cursor));
    }

    @GetMapping(SESSIONS + "/{sessionId}/participants")
    public ResponseEntity<?> participants(@PathVariable String sessionId,
                                          @RequestParam(defaultValue = "50") int limit,
                                          @RequestParam(required = false) String cursor) {
        return ok(service.participants(admin(), sessionId, limit, cursor));
    }

    @PostMapping(SESSIONS + "/{sessionId}/participants")
    public ResponseEntity<?> addParticipants(@PathVariable String sessionId, @RequestHeader(KEY) String key,
                                             @RequestBody JsonNode body) {
        return ok(service.addParticipants(admin(), sessionId, key, body));
    }

    @PostMapping(SESSIONS + "/{sessionId}/participants/{personId}:remove")
    public ResponseEntity<?> removeParticipant(@PathVariable String sessionId, @PathVariable String personId,
                                               @RequestHeader(KEY) String key, @RequestBody JsonNode body) {
        return ok(service.removeParticipant(admin(), sessionId, personId, key, body));
    }

    @PostMapping(SESSIONS + "/{sessionId}/participants:recognize")
    public ResponseEntity<?> recognize(@PathVariable String sessionId, @RequestHeader(KEY) String key,
                                       @RequestBody JsonNode body) {
        return ok(service.recognize(admin(), sessionId, key, body));
    }

    @PostMapping(SESSIONS + "/{sessionId}/records:register")
    public ResponseEntity<?> register(@PathVariable String sessionId, @RequestHeader(KEY) String key,
                                     @RequestBody JsonNode body) {
        return ok(service.register(admin(), sessionId, key, body));
    }

    @GetMapping(ASSIGNMENTS)
    public ResponseEntity<?> assignments(@RequestParam(defaultValue = "50") int limit,
                                         @RequestParam(required = false) String cursor) {
        return ok(service.assignments(user(), limit, cursor));
    }

    @GetMapping(ASSIGNMENTS + "/{sessionId}")
    public ResponseEntity<?> assignment(@PathVariable String sessionId) {
        return ok(service.assignment(user(), sessionId));
    }

    @PostMapping(ASSIGNMENTS + "/{sessionId}:check-in")
    public ResponseEntity<?> checkIn(@PathVariable String sessionId, @RequestHeader(KEY) String key) {
        return ok(service.check(user(), sessionId, key, false));
    }

    @PostMapping(ASSIGNMENTS + "/{sessionId}:check-out")
    public ResponseEntity<?> checkOut(@PathVariable String sessionId, @RequestHeader(KEY) String key) {
        return ok(service.check(user(), sessionId, key, true));
    }

    @PostMapping(ADMIN_POINTS + "/service-records")
    public ResponseEntity<?> standalone(@RequestHeader(KEY) String key, @RequestBody JsonNode body) {
        return ok(service.registerStandalone(admin(), key, body));
    }

    @GetMapping(ADMIN_POINTS + "/service-records")
    public ResponseEntity<?> adminRecords(@RequestParam(required = false) String organizationId,
                                          @RequestParam(required = false) String personId,
                                          @RequestParam(required = false) String sessionId,
                                          @RequestParam(required = false) String category,
                                          @RequestParam(required = false) String from,
                                          @RequestParam(required = false) String through,
                                          @RequestParam(defaultValue = "50") int limit,
                                          @RequestParam(required = false) String cursor) {
        return ok(service.records(admin(), true, organizationId, personId, sessionId, category,
                date(from, "from"), date(through, "through"), null, limit, cursor));
    }

    @GetMapping(ADMIN_POINTS + "/service-records/{recordId}")
    public ResponseEntity<?> record(@PathVariable String recordId) {
        return ok(service.recordHistory(admin(), true, recordId));
    }

    @PostMapping(ADMIN_POINTS + "/service-records/{recordId}/decisions")
    public ResponseEntity<?> change(@PathVariable String recordId, @RequestHeader(KEY) String key,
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
        return workbook("service-records.xlsx", service.exportRecords(admin(), organizationId, personId, sessionId,
                category, date(from, "from"), date(through, "through"), null));
    }

    @GetMapping(MY_POINTS + "/service-records")
    public ResponseEntity<?> myRecords(@RequestParam(required = false) String category,
                                       @RequestParam(required = false) String from,
                                       @RequestParam(required = false) String through,
                                       @RequestParam(defaultValue = "50") int limit,
                                       @RequestParam(required = false) String cursor) {
        return ok(service.records(user(), false, null, null, null, category, date(from, "from"),
                date(through, "through"), null, limit, cursor));
    }

    @GetMapping(MY_POINTS + "/service-records/{recordId}")
    public ResponseEntity<?> myRecord(@PathVariable String recordId) {
        return ok(service.recordHistory(user(), false, recordId));
    }

    @GetMapping(MY_POINTS + "/service-summary")
    public ResponseEntity<?> summary(@RequestParam(required = false) String from,
                                     @RequestParam(required = false) String through) {
        return ok(service.summary(user(), date(from, "from"), date(through, "through")));
    }

    static long admin() {
        return user();
    }

    static long user() {
        Long user = UserContext.getUserId();
        if (user == null) throw new BusinessException(ResultCode.UNAUTHORIZED);
        return user;
    }

    static ResponseEntity<?> ok(Object body) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).cacheControl(CacheControl.noStore()).body(body);
    }

    static ResponseEntity<?> created(String location, Object body) {
        return ResponseEntity.created(URI.create(location)).contentType(MediaType.APPLICATION_JSON)
                .cacheControl(CacheControl.noStore()).body(body);
    }

    static ResponseEntity<byte[]> workbook(String filename, byte[] body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .headers(headers -> headers.setContentDisposition(ContentDisposition.attachment().filename(filename).build()))
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")).body(body);
    }
}
