package cn.jualn.miniapp.module.person.web.membership;

import cn.jualn.miniapp.module.person.web.PersonConverter;
import cn.jualn.miniapp.module.person.web.membership.ChangeLocalMembershipRequest;
import cn.jualn.miniapp.module.person.web.membership.ReplacePersonMembershipsRequest;

import cn.jualn.miniapp.module.person.service.facts.PersonMembershipFacts;

import cn.jualn.miniapp.module.person.web.PersonConverter;
import cn.jualn.miniapp.module.person.service.access.PersonAuthentication;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static cn.jualn.miniapp.module.person.web.PersonHttp.*;

@RestController
@RequiredArgsConstructor
public class PersonMembershipController {
    private final PersonMembershipFacts personMembershipFacts;
    private final PersonAuthentication authentication;

    @ModelAttribute
    public void authenticate() {
        authentication.actor();
    }

    @GetMapping("/v1/admin/persons/{personId}/memberships")
    public ResponseEntity<?> memberships(@PathVariable String personId) {
        return resource(personMembershipFacts.memberships(authentication.actor(), personId), PersonConverter::memberships);
    }

    @PutMapping("/v1/admin/persons/{personId}/memberships")
    public ResponseEntity<?> replace(@PathVariable String personId, @RequestBody ReplacePersonMembershipsRequest body, @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestHeader(value = "If-Match", required = false) String match) {
        return resource(personMembershipFacts.replaceMemberships(authentication.actor(), personId, body.command(), key, match), PersonConverter::memberships);
    }

    @GetMapping("/v1/admin/persons/{personId}/membership-history")
    public ResponseEntity<?> membershipHistory(@PathVariable String personId, @RequestParam(defaultValue = "1") String page, @RequestParam(defaultValue = "20") String pageSize) {
        return ok(PersonConverter.page(personMembershipFacts.membershipHistory(authentication.actor(), personId, page(page), size(pageSize)), h -> PersonConverter.history(h, PersonConverter::memberships)));
    }

    @GetMapping("/v1/admin/organizations/{organizationId}/members")
    public ResponseEntity<?> organizationMembers(@PathVariable String organizationId, @RequestParam(defaultValue = "1") String page, @RequestParam(defaultValue = "20") String pageSize) {
        return ok(PersonConverter.organizationMembers(personMembershipFacts.organizationMembers(authentication.actor(), organizationId, page(page), size(pageSize))));
    }

    @GetMapping("/v1/admin/organizations/{organizationId}/members/{personId}")
    public ResponseEntity<?> localMember(@PathVariable String organizationId, @PathVariable String personId) {
        return resource(personMembershipFacts.localMembership(authentication.actor(), personId, organizationId), PersonConverter::localMembership);
    }

    @PostMapping("/v1/admin/organizations/{organizationId}/members/{personId}/membership-changes")
    public ResponseEntity<?> changeLocalMember(@PathVariable String organizationId, @PathVariable String personId, @RequestBody ChangeLocalMembershipRequest body,
                                               @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestHeader(value = "If-Match", required = false) String match) {
        return resource(personMembershipFacts.changeLocalMembership(authentication.actor(), personId, organizationId, body.command(), key, match), PersonConverter::localMembership);
    }

    @GetMapping("/v1/admin/organizations/{organizationId}/members/{personId}/membership-history")
    public ResponseEntity<?> localHistory(@PathVariable String organizationId, @PathVariable String personId,
                                          @RequestParam(defaultValue = "1") String page, @RequestParam(defaultValue = "20") String pageSize) {
        return ok(PersonConverter.page(personMembershipFacts.localMembershipHistory(authentication.actor(), personId, organizationId, page(page), size(pageSize)), PersonConverter::localHistory));
    }

}
