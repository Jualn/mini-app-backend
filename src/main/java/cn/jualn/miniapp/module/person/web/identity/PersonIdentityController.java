package cn.jualn.miniapp.module.person.web.identity;

import cn.jualn.miniapp.module.person.web.PersonConverter;
import cn.jualn.miniapp.module.person.web.identity.ChangePersonIdentityRequest;

import cn.jualn.miniapp.module.person.service.facts.PersonIdentityFacts;

import cn.jualn.miniapp.module.person.web.PersonConverter;
import cn.jualn.miniapp.module.person.service.access.PersonAuthentication;
import cn.jualn.miniapp.module.person.service.facts.PersonCatalog;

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
public class PersonIdentityController {
    private final PersonIdentityFacts personIdentityFacts;
    private final PersonAuthentication authentication;

    @ModelAttribute
    public void authenticate() {
        authentication.actor();
    }

    @GetMapping("/v1/admin/identity-stages")
    public ResponseEntity<PersonCatalog.Catalog> stages() {
        return ok(personIdentityFacts.stages(authentication.actor()));
    }

    @GetMapping("/v1/admin/persons/{personId}/identity")
    public ResponseEntity<?> identity(@PathVariable String personId) {
        return resource(personIdentityFacts.identity(authentication.actor(), personId), PersonConverter::identity);
    }

    @PostMapping("/v1/admin/persons/{personId}/identity-changes")
    public ResponseEntity<?> changeIdentity(@PathVariable String personId, @RequestBody ChangePersonIdentityRequest body, @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestHeader(value = "If-Match", required = false) String match) {
        return resource(personIdentityFacts.changeIdentity(authentication.actor(), personId, body.command(), key, match), PersonConverter::identity);
    }

    @GetMapping("/v1/admin/persons/{personId}/identity-history")
    public ResponseEntity<?> identityHistory(@PathVariable String personId, @RequestParam(defaultValue = "1") String page, @RequestParam(defaultValue = "20") String pageSize) {
        return ok(PersonConverter.page(personIdentityFacts.identityHistory(authentication.actor(), personId, page(page), size(pageSize)), h -> PersonConverter.history(h, PersonConverter::identity)));
    }

}
