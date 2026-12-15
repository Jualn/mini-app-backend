package cn.jualn.miniapp.module.person.web.organization;

import cn.jualn.miniapp.module.person.web.PersonConverter;
import cn.jualn.miniapp.module.person.web.PersonVO;
import cn.jualn.miniapp.module.person.web.organization.CreatePersonOrganizationRequest;
import cn.jualn.miniapp.module.person.web.organization.EditPersonOrganizationRequest;

import cn.jualn.miniapp.common.web.AdminNamesVO;
import cn.jualn.miniapp.common.web.AdminQuery;
import cn.jualn.miniapp.module.person.web.PersonVO;
import cn.jualn.miniapp.module.person.web.PersonConverter;
import cn.jualn.miniapp.module.person.service.access.PersonAuthentication;
import cn.jualn.miniapp.module.person.service.facts.PersonOrganizations;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static cn.jualn.miniapp.module.person.web.PersonHttp.*;

@RestController
@RequiredArgsConstructor
public class PersonOrganizationsController {
    private final PersonOrganizations organizations;
    private final PersonAuthentication authentication;

    @ModelAttribute
    public void authenticate() {
        authentication.actor();
    }

    @GetMapping("/v1/admin/organizations")
    public ResponseEntity<PersonVO.Page<PersonVO.Organization>> organizations(@RequestParam(defaultValue = "1") String page, @RequestParam(defaultValue = "20") String pageSize, @RequestParam(required = false) String status) {
        return ok(PersonConverter.page(organizations.organizations(authentication.actor(), page(page), size(pageSize), status), PersonConverter::organization));
    }

    @GetMapping("/v1/admin/organizations/names")
    public ResponseEntity<AdminNamesVO.Organizations> names(jakarta.servlet.http.HttpServletRequest request) {
        var ids = AdminQuery.values(request, "organizationId", 100);
        var at = java.time.Instant.now();
        var names = AdminQuery.read(() -> organizations.organizationNames(authentication.actor(), ids));
        return ok(new AdminNamesVO.Organizations(at,
                names.stream().map(AdminNamesVO::organization).toList()));
    }

    @PostMapping("/v1/admin/organizations")
    public ResponseEntity<PersonVO.Organization> createOrganization(@RequestBody CreatePersonOrganizationRequest body, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return resource(organizations.createOrganization(authentication.actor(), body.command(), key), PersonConverter::organization);
    }

    @GetMapping("/v1/admin/organizations/{organizationId}")
    public ResponseEntity<PersonVO.Organization> organization(@PathVariable String organizationId) {
        return resource(organizations.organization(authentication.actor(), organizationId), PersonConverter::organization);
    }

    @PatchMapping("/v1/admin/organizations/{organizationId}")
    public ResponseEntity<PersonVO.Organization> editOrganization(@PathVariable String organizationId, @RequestBody EditPersonOrganizationRequest body, @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestHeader(value = "If-Match", required = false) String match) {
        return resource(organizations.updateOrganization(authentication.actor(), organizationId, body.command(), key, match), PersonConverter::organization);
    }

}
