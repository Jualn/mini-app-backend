package cn.jualn.miniapp.module.person.web.profile;

import cn.jualn.miniapp.module.person.web.PersonConverter;

import cn.jualn.miniapp.module.person.service.facts.PersonFactDirectory;

import cn.jualn.miniapp.module.person.web.PersonConverter;
import cn.jualn.miniapp.module.person.service.access.PersonAuthentication;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static cn.jualn.miniapp.module.person.web.PersonHttp.*;

@RestController
@RequiredArgsConstructor
public class PersonDirectoryController {
    private final PersonFactDirectory personFactDirectory;
    private final PersonAuthentication authentication;

    @ModelAttribute
    public void authenticate() {
        authentication.actor();
    }

    @GetMapping("/v1/admin/persons")
    public ResponseEntity<?> persons(@RequestParam(defaultValue = "1") String page, @RequestParam(defaultValue = "20") String pageSize, @RequestParam(required = false) String organizationId, @RequestParam(required = false) String q, @RequestParam(required = false) String status) {
        return ok(PersonConverter.page(personFactDirectory.persons(authentication.actor(), page(page), size(pageSize), organizationId, q, status), PersonConverter::summary));
    }

}
