package cn.jualn.miniapp.module.person.web.roster;

import cn.jualn.miniapp.module.person.web.PersonConverter;
import cn.jualn.miniapp.module.person.web.roster.ChangeRosterCompletenessRequest;

import cn.jualn.miniapp.module.person.service.facts.RosterCompletenessGovernance;

import cn.jualn.miniapp.module.person.web.PersonConverter;
import cn.jualn.miniapp.module.person.service.access.PersonAuthentication;

import java.util.function.Function;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static cn.jualn.miniapp.module.person.web.PersonHttp.*;

@RestController
@RequiredArgsConstructor
public class RosterCompletenessController {
    private final RosterCompletenessGovernance rosterCompletenessGovernance;
    private final PersonAuthentication authentication;

    @ModelAttribute
    public void authenticate() {
        authentication.actor();
    }

    @GetMapping("/v1/admin/organizations/{organizationId}/roster-completeness")
    public ResponseEntity<?> rosterCompleteness(@PathVariable String organizationId) {
        return resource(rosterCompletenessGovernance.rosterCompleteness(authentication.actor(), organizationId), Function.identity());
    }

    @PostMapping("/v1/admin/organizations/{organizationId}/roster-completeness/changes")
    public ResponseEntity<?> changeRosterCompleteness(@PathVariable String organizationId, @RequestBody ChangeRosterCompletenessRequest body,
                                                      @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestHeader(value = "If-Match", required = false) String match) {
        return resource(rosterCompletenessGovernance.changeRosterCompleteness(authentication.actor(), organizationId, body.command(), key, match), Function.identity());
    }

    @GetMapping("/v1/admin/organizations/{organizationId}/roster-completeness/history")
    public ResponseEntity<?> rosterCompletenessHistory(@PathVariable String organizationId, @RequestParam(defaultValue = "1") String page, @RequestParam(defaultValue = "20") String pageSize) {
        return ok(PersonConverter.page(rosterCompletenessGovernance.rosterCompletenessHistory(authentication.actor(), organizationId, page(page), size(pageSize)), Function.identity()));
    }

}
