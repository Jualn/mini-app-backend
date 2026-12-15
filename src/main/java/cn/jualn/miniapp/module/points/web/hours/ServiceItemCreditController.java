package cn.jualn.miniapp.module.points.web.hours;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import static cn.jualn.miniapp.module.points.web.hours.ServiceHoursController.*;
import static cn.jualn.miniapp.module.points.web.PointsHttp.*;

@RestController
@RequiredArgsConstructor
public class ServiceItemCreditController {
    private final cn.jualn.miniapp.module.points.service.hours.ServiceCreditChanges credits;

    @PostMapping(ADMIN_POINTS + "/service-items/{itemId}/credit/previews")
    ResponseEntity<JsonNode> previewCredit(@PathVariable String itemId, @RequestHeader(KEY) String key, @RequestBody JsonNode body) {
        return ok(credits.change(admin(), itemId, key, body, false));
    }

    @PostMapping(ADMIN_POINTS + "/service-items/{itemId}/credit/commit")
    ResponseEntity<JsonNode> applyCredit(@PathVariable String itemId, @RequestHeader(KEY) String key, @RequestBody JsonNode body) {
        return ok(credits.change(admin(), itemId, key, body, true));
    }

}
