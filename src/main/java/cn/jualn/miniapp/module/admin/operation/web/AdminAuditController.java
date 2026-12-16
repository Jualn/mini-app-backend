package cn.jualn.miniapp.module.admin.operation.web;
import cn.jualn.miniapp.module.admin.operation.service.history.AdminAuditPage;
import cn.jualn.miniapp.module.admin.operation.service.history.AdminAuditQuery;
import cn.jualn.miniapp.module.admin.operation.service.history.AdminAuditQueries;

import cn.jualn.miniapp.module.admin.auth.service.AdminTokenService;
import cn.jualn.miniapp.common.time.PlatformTime;
import java.time.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController @RequiredArgsConstructor
public class AdminAuditController {
    private final AdminTokenService tokens;
    private final AdminAuditQueries queries;
    @GetMapping(value="/v1/admin/authorization/duty-history",produces=MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<AdminAuditPageResponse> duties(@RequestParam String occurredAfter,@RequestParam String occurredBefore,
        @RequestParam(required=false) String personId,@RequestParam(required=false) String userId,@RequestParam(required=false) String source,
        @RequestParam(defaultValue="20") int pageSize,@RequestParam(required=false) String cursor) {
        long actor=actor();return ok(queries.page(new AdminAuditQuery("DUTY",actor,time(occurredAfter),time(occurredBefore),personId,userId,source,null,null,null,null,null,pageSize),cursor));
    }
    @GetMapping(value="/v1/admin/operation-audits",produces=MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<AdminAuditPageResponse> operations(@RequestParam String occurredAfter,@RequestParam String occurredBefore,
        @RequestParam(required=false) String actorUserId,@RequestParam(required=false) String operationId,
        @RequestParam(required=false) String targetType,@RequestParam(required=false) String targetId,@RequestParam(required=false) String result,
        @RequestParam(defaultValue="20") int pageSize,@RequestParam(required=false) String cursor) {
        long actor=actor();return ok(queries.page(new AdminAuditQuery("OPERATION",actor,time(occurredAfter),time(occurredBefore),null,null,null,actorUserId,operationId,targetType,targetId,result,pageSize),cursor));
    }
    private long actor() {long actor=AdminAuditHttpAccess.authenticate(tokens);queries.root(actor);return actor;}
    private LocalDateTime time(String value) {
        try {return PlatformTime.fromApiToUtc(OffsetDateTime.parse(value));}
        catch(java.time.format.DateTimeParseException failure) {throw AdminAuditQueries.invalid();}
    }
    private ResponseEntity<AdminAuditPageResponse> ok(AdminAuditPage value) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(AdminAuditPageResponse.from(value));
    }
}
