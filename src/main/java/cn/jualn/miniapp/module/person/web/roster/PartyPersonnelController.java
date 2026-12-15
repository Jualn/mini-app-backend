package cn.jualn.miniapp.module.person.web.roster;

import cn.jualn.miniapp.module.person.web.PersonnelPageResponse;


import cn.jualn.miniapp.module.person.service.roster.PartyRosterImportQueries;

import cn.jualn.miniapp.module.person.service.access.PersonAuthentication;
import cn.jualn.miniapp.module.person.service.roster.PartyPersonnelDirectory;
import cn.jualn.miniapp.module.person.service.roster.PartyPersonnelDirectory.OrganizationPage;
import cn.jualn.miniapp.module.person.service.roster.PartyPersonnelPlans;
import cn.jualn.miniapp.module.person.service.roster.PartyCohorts;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class PartyPersonnelController {
    private final PersonAuthentication authentication;
    private final PartyPersonnelDirectory directory;
    private final PartyRosterImportQueries partyRosterImportQueries;
    private final PartyCohorts cohorts;

    @GetMapping("/v1/admin/party-personnel/organizations/{organizationId}/cohorts")
    public ResponseEntity<PartyCohortResponse.Page> cohorts(@PathVariable String organizationId,
            @RequestParam(required = false) String stageId, @RequestParam(defaultValue = "1") String page,
            @RequestParam(defaultValue = "20") String pageSize) {
        var result = cohorts.list(authentication.actor(), organizationId, stageId,
                cn.jualn.miniapp.module.person.web.PersonHttp.page(page),
                cn.jualn.miniapp.module.person.web.PersonHttp.size(pageSize));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(PartyCohortResponse.Page.from(result));
    }

    @PostMapping("/v1/admin/party-personnel/organizations/{organizationId}/cohorts")
    public ResponseEntity<PartyCohortResponse> createCohort(@PathVariable String organizationId, @RequestBody byte[] body,
            @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var cohort = cohorts.create(authentication.actor(), organizationId,
                cn.jualn.miniapp.module.person.web.PersonnelRequestBody.body(body, PartyCohorts.Create.class), key);
        return ResponseEntity.status(201).cacheControl(CacheControl.noStore()).body(PartyCohortResponse.from(cohort));
    }

    private static final int MAX_WORKFLOW_BODY_BYTES = 16_000_000;
    private final PartyPersonnelPlans plans;
    private final cn.jualn.miniapp.module.person.service.binding.ManagedPersonBindingService bindings;

    @GetMapping("/v1/admin/party-personnel/organizations/{organizationId}/members/{personId}/account-options")
    public ResponseEntity<?> accounts(@PathVariable String organizationId,@PathVariable String personId,
            @RequestParam String q,@RequestParam(defaultValue="1") String page,@RequestParam(defaultValue="20") String pageSize) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(directory.accounts(authentication.actor(),organizationId,personId,q,cn.jualn.miniapp.module.person.web.PersonHttp.page(page),cn.jualn.miniapp.module.person.web.PersonHttp.size(pageSize)));
    }
    @GetMapping("/v1/admin/party-personnel/organizations/{organizationId}/members/{personId}/account-binding")
    public ResponseEntity<?> binding(@PathVariable String organizationId,@PathVariable String personId) {
        var r=bindings.getPartyBinding(authentication.actor(),organizationId,personId);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).eTag(r.etag()).body(r.value());
    }
    @PostMapping("/v1/admin/party-personnel/organizations/{organizationId}/members/{personId}/account-binding")
    public ResponseEntity<?> changeBinding(@PathVariable String organizationId,@PathVariable String personId,@RequestBody byte[] body,
            @RequestHeader(value="Idempotency-Key",required=false) String key,@RequestHeader(value="If-Match",required=false) String match) {
        var r=bindings.changePartyBinding(authentication.actor(),organizationId,personId,
                cn.jualn.miniapp.module.person.web.PersonnelRequestBody.body(body,cn.jualn.miniapp.module.person.bo.PersonnelAccountBO.BindingChange.class),key,match);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).eTag(r.etag()).body(r.value());
    }

    @PostMapping("/v1/admin/party-personnel/organizations/{organizationId}/matches")
    public ResponseEntity<PartyPersonnelPlans.Match> match(@PathVariable String organizationId, @RequestBody byte[] body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(plans.match(authentication.actor(), organizationId,
                cn.jualn.miniapp.module.person.web.PersonnelRequestBody.body(body, PartyPersonnelPlans.MatchRequest.class)));
    }

    @PostMapping("/v1/admin/party-personnel/organizations/{organizationId}/plans")
    public ResponseEntity<PartyPersonnelPlans.Plan> preview(@PathVariable String organizationId, @RequestBody byte[] body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(plans.preview(authentication.actor(), organizationId,
                cn.jualn.miniapp.module.person.web.PersonnelRequestBody.body(body, PartyPersonnelPlans.Request.class, MAX_WORKFLOW_BODY_BYTES)));
    }

    @PostMapping("/v1/admin/party-personnel/organizations/{organizationId}/plans/{planId}:commit")
    public ResponseEntity<PartyPersonnelPlans.Receipt> commit(@PathVariable String organizationId, @PathVariable String planId,
            @RequestBody byte[] body, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(plans.commit(authentication.actor(), organizationId, planId,
                cn.jualn.miniapp.module.person.web.PersonnelRequestBody.body(body, PartyPersonnelPlans.Confirm.class, MAX_WORKFLOW_BODY_BYTES), key));
    }

    @GetMapping("/v1/admin/party-personnel/organizations")
    public ResponseEntity<OrganizationPage> organizations(
            @RequestParam(defaultValue = "1") String page,
            @RequestParam(defaultValue = "20") String pageSize,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String q) {
        long actor = authentication.actor();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(directory.organizations(actor, cn.jualn.miniapp.module.person.web.PersonHttp.page(page), cn.jualn.miniapp.module.person.web.PersonHttp.size(pageSize), type, q));
    }

    @GetMapping("/v1/admin/party-personnel/organizations/{organizationId}/members")
    public ResponseEntity<PartyPersonnelDirectory.MemberPage> members(
            @PathVariable String organizationId,
            @RequestParam(defaultValue = "1") String page,
            @RequestParam(defaultValue = "20") String pageSize,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String stageId,
            @RequestParam(required = false) String cohortId,
            @RequestParam(required = false) Integer admissionYear) {
        long actor = authentication.actor();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(directory.members(actor, organizationId, cn.jualn.miniapp.module.person.web.PersonHttp.page(page), cn.jualn.miniapp.module.person.web.PersonHttp.size(pageSize),
                        q, stageId, cohortId, admissionYear));
    }

    @GetMapping("/v1/admin/party-personnel/organizations/{organizationId}/members/{personId}")
    public ResponseEntity<PartyPersonnelDirectory.Member> member(@PathVariable String organizationId,
                                                                  @PathVariable String personId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(directory.member(authentication.actor(), organizationId, personId));
    }

    @GetMapping("/v1/admin/party-personnel/organizations/{organizationId}/imports")
    public ResponseEntity<?> imports(@PathVariable String organizationId,
            @RequestParam(defaultValue = "1") String page, @RequestParam(defaultValue = "20") String pageSize) {
        var results = partyRosterImportQueries.organizationImports(authentication.actor(), organizationId,
                cn.jualn.miniapp.module.person.web.PersonHttp.page(page), cn.jualn.miniapp.module.person.web.PersonHttp.size(pageSize));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(PersonnelPageResponse.from(results, java.util.function.Function.identity()));
    }
}
