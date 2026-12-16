package cn.jualn.miniapp.module.person.web.identity;

import cn.jualn.miniapp.module.person.web.PersonnelPageResponse;


import cn.dev33.satoken.stp.StpUtil;
import cn.jualn.miniapp.module.person.service.binding.PartyIdentityClaims;
import cn.jualn.miniapp.module.person.service.roster.RosterApplicationThrottle;
import cn.jualn.miniapp.module.user.service.account.UserAccountService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import static cn.jualn.miniapp.module.person.web.PersonHttp.ok;
import static cn.jualn.miniapp.module.person.web.PersonHttp.resource;
import static cn.jualn.miniapp.module.person.web.PersonnelRequestBody.body;
import static cn.jualn.miniapp.module.person.web.PersonnelRequestBody.query;

@RestController
@RequiredArgsConstructor
public class PartyIdentityController {
    private final PartyIdentityClaims identityClaims;
    private final UserAccountService users;
    private final RosterApplicationThrottle throttle;

    private long mini() {
        StpUtil.checkLogin();
        long user = StpUtil.getLoginIdAsLong();
        users.assertLoginAllowed(user);
        return user;
    }

    @GetMapping("/v1/users/me/party-identity")
    public ResponseEntity<PartyIdentityResponses.MyIdentity> myIdentity(HttpServletRequest request) {
        long user = mini();
        query(request, Set.of());
        return ok(PartyIdentityResponseMapper.myIdentity(identityClaims.myIdentity(user)));
    }

    @PostMapping("/v1/users/me/party-identity-applications")
    public ResponseEntity<PartyIdentityResponses.Application> apply(@RequestBody byte[] input, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        long user = mini();
        throttle.require(user);
        var request = body(input, PartyIdentityClaimRequest.class);
        // JSON null is accepted by Jackson; retain the service's original body violation.
        return resource(identityClaims.apply(user, request == null ? null : request.command(), key), PartyIdentityResponseMapper::application);
    }

    @GetMapping("/v1/users/me/party-identity-applications")
    public ResponseEntity<PersonnelPageResponse<PartyIdentityResponses.Application>> applications(@RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int pageSize) {
        return ok(PersonnelPageResponse.from(identityClaims.applications(mini(), page, pageSize), PartyIdentityResponseMapper::application));
    }

}
