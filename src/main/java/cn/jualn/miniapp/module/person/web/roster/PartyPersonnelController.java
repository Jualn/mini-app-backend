package cn.jualn.miniapp.module.person.web.roster;

import cn.jualn.miniapp.module.person.model.PersonnelAccounts;
import cn.jualn.miniapp.module.person.service.access.PersonAuthentication;
import cn.jualn.miniapp.module.person.service.binding.ManagedPersonBindingService;
import cn.jualn.miniapp.module.person.service.roster.PartyCohorts;
import cn.jualn.miniapp.module.person.service.roster.PartyPersonnelDirectory;
import cn.jualn.miniapp.module.person.service.roster.PartyPersonnelPlans;
import cn.jualn.miniapp.module.person.service.roster.PartyRosterImportQueries;
import cn.jualn.miniapp.module.person.web.PersonHttp;
import cn.jualn.miniapp.module.person.web.PersonnelPageResponse;
import cn.jualn.miniapp.module.person.web.PersonnelRequestBody;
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
    private static final int MAX_WORKFLOW_BODY_BYTES = 16_000_000;
    private final PersonAuthentication authentication;
    private final PartyPersonnelDirectory directory;
    private final PartyRosterImportQueries partyRosterImportQueries;
    private final PartyCohorts cohorts;
    private final PartyPersonnelPlans plans;
    private final ManagedPersonBindingService bindings;

    @GetMapping("/v1/admin/party-personnel/organizations/{organizationId}/cohorts")
    public ResponseEntity<PartyCohortResponse.Page> cohorts(@PathVariable String organizationId,
            @RequestParam(required = false) String stageId, @RequestParam(defaultValue = "1") String page,
            @RequestParam(defaultValue = "20") String pageSize) {
        var result = cohorts.list(authentication.actor(), organizationId, stageId,
                PersonHttp.page(page),
                PersonHttp.size(pageSize));
        return PersonHttp.ok(PartyCohortResponse.Page.from(result));
    }

    @PostMapping("/v1/admin/party-personnel/organizations/{organizationId}/cohorts")
    public ResponseEntity<PartyCohortResponse> createCohort(@PathVariable String organizationId, @RequestBody byte[] body,
            @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var cohort = cohorts.create(authentication.actor(), organizationId,
                PersonnelRequestBody.body(body, PartyCohorts.Create.class), key);
        return ResponseEntity.status(201).cacheControl(CacheControl.noStore()).body(PartyCohortResponse.from(cohort));
    }

    @GetMapping("/v1/admin/party-personnel/organizations/{organizationId}/members/{personId}/account-options")
    public ResponseEntity<PartyPersonnelResponses.AccountPage> accounts(@PathVariable String organizationId,@PathVariable String personId,
            @RequestParam String q,@RequestParam(defaultValue="1") String page,@RequestParam(defaultValue="20") String pageSize) {
        var result = directory.accounts(authentication.actor(), organizationId, personId, q,
                PersonHttp.page(page), PersonHttp.size(pageSize));
        return PersonHttp.ok(PartyPersonnelResponses.AccountPage.from(result));
    }

    @GetMapping("/v1/admin/party-personnel/organizations/{organizationId}/members/{personId}/account-binding")
    public ResponseEntity<PartyPersonnelResponses.Binding> binding(@PathVariable String organizationId,@PathVariable String personId) {
        var r=bindings.getPartyBinding(authentication.actor(),organizationId,personId);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).eTag(r.etag()).body(PartyPersonnelResponses.Binding.from(r.value()));
    }

    @PostMapping("/v1/admin/party-personnel/organizations/{organizationId}/members/{personId}/account-binding")
    public ResponseEntity<PartyPersonnelResponses.Binding> changeBinding(@PathVariable String organizationId,@PathVariable String personId,@RequestBody byte[] body,
            @RequestHeader(value="Idempotency-Key",required=false) String key,@RequestHeader(value="If-Match",required=false) String match) {
        var r=bindings.changePartyBinding(authentication.actor(),organizationId,personId,
                PersonnelRequestBody.body(body,PersonnelAccounts.BindingChange.class),key,match);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).eTag(r.etag()).body(PartyPersonnelResponses.Binding.from(r.value()));
    }

    @PostMapping("/v1/admin/party-personnel/organizations/{organizationId}/matches")
    public ResponseEntity<PartyPersonnelResponses.Match> match(@PathVariable String organizationId, @RequestBody byte[] body) {
        var result = plans.match(authentication.actor(), organizationId,
                PersonnelRequestBody.body(body, PartyPersonnelPlans.MatchRequest.class));
        return PersonHttp.ok(PartyPersonnelResponses.Match.from(result));
    }

    @PostMapping("/v1/admin/party-personnel/organizations/{organizationId}/plans")
    public ResponseEntity<PartyPersonnelResponses.Plan> preview(@PathVariable String organizationId, @RequestBody byte[] body) {
        var result = plans.preview(authentication.actor(), organizationId,
                PersonnelRequestBody.body(body, PartyPersonnelPlans.Request.class, MAX_WORKFLOW_BODY_BYTES));
        return PersonHttp.ok(PartyPersonnelResponses.Plan.from(result));
    }

    @PostMapping("/v1/admin/party-personnel/organizations/{organizationId}/plans/{planId}:commit")
    public ResponseEntity<PartyPersonnelResponses.Receipt> commit(@PathVariable String organizationId, @PathVariable String planId,
            @RequestBody byte[] body, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var result = plans.commit(authentication.actor(), organizationId, planId,
                PersonnelRequestBody.body(body, PartyPersonnelPlans.Confirm.class, MAX_WORKFLOW_BODY_BYTES), key);
        return PersonHttp.ok(PartyPersonnelResponses.Receipt.from(result));
    }

    @GetMapping("/v1/admin/party-personnel/organizations")
    public ResponseEntity<PartyPersonnelResponses.OrganizationPage> organizations(
            @RequestParam(defaultValue = "1") String page,
            @RequestParam(defaultValue = "20") String pageSize,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String q) {
        long actor = authentication.actor();
        var result = directory.organizations(actor, PersonHttp.page(page), PersonHttp.size(pageSize), type, q);
        return PersonHttp.ok(PartyPersonnelResponses.OrganizationPage.from(result));
    }

    @GetMapping("/v1/admin/party-personnel/organizations/{organizationId}/members")
    public ResponseEntity<PartyPersonnelResponses.MemberPage> members(
            @PathVariable String organizationId,
            @RequestParam(defaultValue = "1") String page,
            @RequestParam(defaultValue = "20") String pageSize,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String stageId,
            @RequestParam(required = false) String cohortId,
            @RequestParam(required = false) Integer admissionYear) {
        long actor = authentication.actor();
        var result = directory.members(actor, organizationId, PersonHttp.page(page), PersonHttp.size(pageSize),
                q, stageId, cohortId, admissionYear);
        return PersonHttp.ok(PartyPersonnelResponses.MemberPage.from(result));
    }

    @GetMapping("/v1/admin/party-personnel/organizations/{organizationId}/member-filter-options")
    public ResponseEntity<PartyPersonnelResponses.MemberFilterOptions> memberFilterOptions(@PathVariable String organizationId) {
        return PersonHttp.ok(new PartyPersonnelResponses.MemberFilterOptions(
                directory.memberAdmissionYears(authentication.actor(), organizationId)));
    }

    @GetMapping("/v1/admin/party-personnel/organizations/{organizationId}/members/{personId}")
    public ResponseEntity<PartyPersonnelResponses.Member> member(@PathVariable String organizationId,
                                                                  @PathVariable String personId) {
        var result = directory.member(authentication.actor(), organizationId, personId);
        return PersonHttp.ok(PartyPersonnelResponses.Member.from(result));
    }

    @GetMapping("/v1/admin/party-personnel/organizations/{organizationId}/draft-imports")
    public ResponseEntity<PersonnelPageResponse<RosterResponses.DraftImport>> draftImports(@PathVariable String organizationId,
            @RequestParam(defaultValue = "1") String page, @RequestParam(defaultValue = "20") String pageSize) {
        var results = partyRosterImportQueries.draftImports(authentication.actor(), organizationId,
                PersonHttp.page(page), PersonHttp.size(pageSize));
        return PersonHttp.ok(PersonnelPageResponse.from(results, row ->
                new RosterResponses.DraftImport(row.importId(), row.sourceReference(), row.state(), row.expiresAt())));
    }

    @GetMapping("/v1/admin/party-personnel/organizations/{organizationId}/imports")
    public ResponseEntity<PersonnelPageResponse<RosterResponses.OrganizationImport>> imports(@PathVariable String organizationId,
            @RequestParam(defaultValue = "1") String page, @RequestParam(defaultValue = "20") String pageSize) {
        var results = partyRosterImportQueries.organizationImports(authentication.actor(), organizationId,
                PersonHttp.page(page), PersonHttp.size(pageSize));
        return PersonHttp.ok(PersonnelPageResponse.from(results, RosterResponseMapper::organizationImport));
    }
}
