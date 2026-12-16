package cn.jualn.miniapp.module.points.web.acceptance;

import cn.jualn.miniapp.module.person.service.access.PersonAuthentication;
import cn.jualn.miniapp.module.points.web.acceptance.AcceptanceSettingResponse.Page;
import cn.jualn.miniapp.module.points.service.acceptance.PointAcceptanceSettingsService.Setting;
import cn.jualn.miniapp.module.points.service.acceptance.PointAcceptanceSettingsService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/v1/admin/points/accepting-organizations")
public class PointAcceptanceSettingsController {
    private final PointAcceptanceSettingsService settings;
    private final PersonAuthentication authentication;
    @GetMapping
    public ResponseEntity<Page> list(@RequestParam(defaultValue="1") int page, @RequestParam(defaultValue="20") int pageSize) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Page.from(settings.list(authentication.actor(), page, pageSize)));
    }
    @GetMapping("/{organizationId}")
    public ResponseEntity<AcceptanceSettingResponse> get(@PathVariable String organizationId) {
        return resource(settings.get(authentication.actor(), organizationId));
    }
    @GetMapping("/{organizationId}/decisions")
    public ResponseEntity<Page> history(@PathVariable String organizationId, @RequestParam(defaultValue="1") int page,
                                        @RequestParam(defaultValue="20") int pageSize) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Page.from(settings.history(authentication.actor(), organizationId, page, pageSize)));
    }
    @PostMapping("/{organizationId}/decisions")
    public ResponseEntity<AcceptanceSettingResponse> decide(@PathVariable String organizationId, @RequestBody AcceptanceDecisionRequest body,
            @RequestHeader(value="Idempotency-Key",required=false) String key, @RequestHeader(value="If-Match",required=false) String match) {
        return resource(settings.decide(authentication.actor(), organizationId, body == null ? null : body.command(), key, match));
    }
    private static ResponseEntity<AcceptanceSettingResponse> resource(Setting result) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).eTag("\""+result.version()+"\"").body(AcceptanceSettingResponse.from(result));
    }
}
