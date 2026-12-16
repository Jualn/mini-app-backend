package cn.jualn.miniapp.module.person.web.access;

import cn.jualn.miniapp.module.person.model.PersonScopeGrant.Domain;
import cn.jualn.miniapp.module.person.service.access.PersonAuthentication;
import cn.jualn.miniapp.module.person.service.facts.PersonScopeGovernance;
import cn.jualn.miniapp.module.person.web.PersonConverter;
import cn.jualn.miniapp.module.person.web.PersonVO;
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

import static cn.jualn.miniapp.module.person.PersonProblems.invalid;
import static cn.jualn.miniapp.module.person.web.PersonHttp.*;

@RestController
@RequiredArgsConstructor
public class PersonScopesController {
    private final PersonScopeGovernance personScopeGovernance;
    private final PersonAuthentication authentication;

    @ModelAttribute
    public void authenticate() {
        authentication.actor();
    }

    @GetMapping("/v1/admin/person-management-scopes")
    public ResponseEntity<PersonVO.Page<PersonVO.Scope>> scopes(@RequestParam(defaultValue = "1") String page, @RequestParam(defaultValue = "20") String pageSize, @RequestParam(required = false) String granteeUserId, @RequestParam(required = false) String domain) {
        Domain d = null;
        if (domain != null) {
            try {
                d = Domain.valueOf(domain);
            } catch (IllegalArgumentException e) {
                throw invalid("domain");
            }
        }
        return ok(PersonConverter.page(personScopeGovernance.scopes(authentication.actor(), page(page), size(pageSize), granteeUserId == null ? null : PersonAuthentication.userId(granteeUserId), d), PersonConverter::scope));
    }

    @GetMapping("/v1/admin/person-management-scopes/{scopeGrantId}")
    public ResponseEntity<PersonVO.Scope> scope(@PathVariable String scopeGrantId) {
        return resource(personScopeGovernance.scope(authentication.actor(), scopeGrantId), PersonConverter::scope);
    }

    @PostMapping("/v1/admin/person-management-scopes/{scopeGrantId}:revoke")
    public ResponseEntity<PersonVO.Scope> revoke(@PathVariable String scopeGrantId, @RequestBody RevokePersonScopeRequest body, @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestHeader(value = "If-Match", required = false) String match) {
        return resource(personScopeGovernance.revoke(authentication.actor(), scopeGrantId, body.command(), key, match), PersonConverter::scope);
    }

}
