package cn.jualn.miniapp.module.person.web.roster;

import cn.jualn.miniapp.module.person.model.roster.RosterImportModels;


import cn.jualn.miniapp.module.person.web.PersonnelPageResponse;
import cn.jualn.miniapp.module.person.web.PersonnelAuditResponse;


import cn.jualn.miniapp.module.person.model.roster.RosterImportModels.Commit;
import cn.jualn.miniapp.module.person.model.roster.RosterEntryModels.Correction;
import cn.jualn.miniapp.module.person.model.roster.RosterEntryModels.EntryQuery;
import cn.jualn.miniapp.module.person.model.roster.RosterWorkbookModels.Mapping;
import cn.jualn.miniapp.module.person.service.access.PersonAuthentication;
import cn.jualn.miniapp.module.person.service.roster.PartyRosterEntries;
import cn.jualn.miniapp.module.person.service.roster.PartyRosterImportQueries;
import cn.jualn.miniapp.module.person.service.roster.PartyRosterImports;
import cn.jualn.miniapp.module.person.service.roster.RosterUploadService;
import cn.jualn.miniapp.module.person.service.roster.RosterWorkbook;
import cn.jualn.miniapp.module.person.service.support.PersonnelValues;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import static cn.jualn.miniapp.module.person.web.PersonHttp.ok;
import static cn.jualn.miniapp.module.person.web.PersonHttp.resource;
import static cn.jualn.miniapp.module.person.web.PersonnelRequestBody.body;
import static cn.jualn.miniapp.module.person.web.PersonnelRequestBody.query;

@RestController
@RequiredArgsConstructor
public class PartyRosterController {
    private final PartyRosterImports roster;
    private final PartyRosterEntries partyRosterEntries;
    private final PartyRosterImportQueries partyRosterImportQueries;
    private final RosterUploadService rosterUploadService;
    private final PersonAuthentication authentication;

    private long admin() {
        return authentication.actor();
    }

    @GetMapping("/v1/admin/party-roster-imports")
    public ResponseEntity<PersonnelPageResponse<RosterResponses.Import>> imports(@RequestParam(defaultValue = "1") int page,
                                     @RequestParam(defaultValue = "20") int pageSize,
                                     @RequestParam(required = false) String state,
                                     HttpServletRequest request) {
        long actor = admin();
        query(request, java.util.Set.of("page", "pageSize", "state"));
        return ok(PersonnelPageResponse.from(partyRosterImportQueries.imports(actor, page, pageSize, state), RosterResponseMapper::rosterImport));
    }

    @GetMapping("/v1/admin/party-roster-imports/creation-receipt")
    public ResponseEntity<RosterResponses.CreationRecovery> creationReceipt(@RequestParam String organizationId,
                                             @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                             HttpServletRequest request) {
        long actor = admin();
        query(request, Set.of("organizationId"));
        return ok(RosterResponseMapper.recovery(partyRosterImportQueries.creationReceipt(actor, organizationId, key)));
    }

    @PostMapping(value = "/v1/admin/party-roster-imports", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<RosterResponses.Import> upload(@RequestPart MultipartFile file,
                                    @RequestParam String organizationId,
                                    @RequestParam String sourceReference,
                                    @RequestHeader(value = "Idempotency-Key", required = false) String key) throws java.io.IOException {
        long actor = admin();
        if (file.getSize() > RosterWorkbook.MAX_BYTES)
            throw PersonnelValues.problem(HttpStatus.PAYLOAD_TOO_LARGE, "payload-too-large");
        return resource(rosterUploadService.upload(actor, organizationId, sourceReference, file.getOriginalFilename(), file.getContentType(), file.getBytes(), key), RosterResponseMapper::rosterImport);
    }

    @GetMapping("/v1/admin/party-roster-imports/{importId}")
    public ResponseEntity<RosterResponses.Import> getImport(@PathVariable String importId) {
        return resource(partyRosterImportQueries.getImport(admin(), importId), RosterResponseMapper::rosterImport);
    }

    @PutMapping("/v1/admin/party-roster-imports/{importId}/mapping")
    public ResponseEntity<RosterResponses.Import> map(@PathVariable String importId, @RequestBody byte[] input, @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestHeader(value = "If-Match", required = false) String match) {
        long actor = admin();
        return resource(roster.map(actor, importId, body(input, Mapping.class), key, match), RosterResponseMapper::rosterImport);
    }

    @GetMapping("/v1/admin/party-roster-imports/{importId}/rows")
    public ResponseEntity<RosterResponses.PreviewPage> rows(@PathVariable String importId, @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int pageSize,
                                  @RequestParam(defaultValue = "INCREMENTAL") String mode) {
        return resource(roster.rows(admin(), importId, page, pageSize, mode), RosterResponseMapper::preview);
    }

    @GetMapping("/v1/admin/party-roster-imports/{importId}/results")
    public ResponseEntity<RosterImportModels.ImportResults> importResults(@PathVariable String importId,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int pageSize) {
        return ok(partyRosterImportQueries.results(admin(), importId, page, pageSize));
    }

    @GetMapping("/v1/admin/party-roster-imports/{importId}/sheets")
    public ResponseEntity<RosterResponses.WorkbookSheets> sheets(@PathVariable String importId) {
        return resource(partyRosterImportQueries.sheets(admin(),importId),RosterResponseMapper::sheets);
    }

    @GetMapping("/v1/admin/party-roster-imports/{importId}/columns")
    public ResponseEntity<RosterResponses.HeaderColumns> columns(@PathVariable String importId,@RequestParam int sheetIndex,@RequestParam int headerRow,HttpServletRequest request) {
        long actor=admin();query(request,java.util.Set.of("sheetIndex","headerRow"));
        return resource(partyRosterImportQueries.columns(actor,importId,sheetIndex,headerRow),RosterResponseMapper::columns);
    }

    @PostMapping("/v1/admin/party-roster-imports/{importId}:commit")
    public ResponseEntity<RosterResponses.Import> commit(@PathVariable String importId, @RequestBody byte[] input, @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestHeader(value = "If-Match", required = false) String match) {
        long actor = admin();
        return resource(roster.commit(actor, importId, body(input, Commit.class), key, match), RosterResponseMapper::rosterImport);
    }

    @GetMapping("/v1/admin/party-roster-entries")
    public ResponseEntity<PersonnelPageResponse<RosterResponses.Entry>> entries(@RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int pageSize, @RequestParam(required = false) String organizationId, @RequestParam(required = false) String linkState, @RequestParam(required = false) String stageId, @RequestParam(required = false) String baselineStatus, @RequestParam(required = false) String q, @RequestParam(required = false) String identityVerification) {
        return ok(PersonnelPageResponse.from(partyRosterEntries.entries(admin(), page, pageSize, new EntryQuery(organizationId, linkState, stageId, baselineStatus, q, identityVerification)), RosterResponseMapper::entry));
    }

    @GetMapping("/v1/admin/party-roster-entries/{rosterEntryId}")
    public ResponseEntity<RosterResponses.Entry> entry(@PathVariable String rosterEntryId) {
        return resource(partyRosterEntries.entry(admin(), rosterEntryId), RosterResponseMapper::entry);
    }

    @PutMapping("/v1/admin/party-roster-entries/{rosterEntryId}")
    public ResponseEntity<RosterResponses.Entry> correct(@PathVariable String rosterEntryId, @RequestBody byte[] input, @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestHeader(value = "If-Match", required = false) String match) {
        long actor = admin();
        return resource(partyRosterEntries.correct(actor, rosterEntryId, body(input, Correction.class), key, match), RosterResponseMapper::entry);
    }

    @GetMapping("/v1/admin/party-roster-entries/{rosterEntryId}/history")
    public ResponseEntity<PersonnelPageResponse<PersonnelAuditResponse>> rosterHistory(@PathVariable String rosterEntryId, @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int pageSize) {
        return ok(PersonnelPageResponse.from(partyRosterEntries.history(admin(), rosterEntryId, page, pageSize), PersonnelAuditResponse::from));
    }

}
