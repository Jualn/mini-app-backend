package cn.jualn.miniapp.module.points.web.competition;

import java.util.Map;

import cn.jualn.miniapp.module.points.model.PointsPage.PageResult;

import cn.jualn.miniapp.module.points.service.competition.CompetitionClaims;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import static cn.jualn.miniapp.module.points.web.hours.ServiceHoursController.*;
import static cn.jualn.miniapp.module.points.web.PointsHttp.*;

@RestController
@RequiredArgsConstructor
public class CompetitionController {
    private static final String MY_CLAIMS = MY_POINTS + "/competition-claims";
    private static final String CLAIMS = ADMIN_POINTS + "/competition-claims";
    private static final String RECORDS = ADMIN_POINTS + "/competition-records";
    private final CompetitionClaims competition;

    @GetMapping(MY_POINTS + "/intake-options")
    ResponseEntity<PageResult<CompetitionClaims.IntakeOption>> intake(@RequestParam String organizationId, @RequestParam(defaultValue = "50") int limit,
                             @RequestParam(required = false) String cursor) {
        return ok(competition.intake(user(), organizationId, limit, cursor));
    }

    @GetMapping(MY_POINTS + "/competition-editions")
    ResponseEntity<PageResult<CompetitionClaims.EditionDetail>> myEditions(@RequestParam String organizationId, @RequestParam(defaultValue = "50") int limit,
                                 @RequestParam(required = false) String cursor) {
        return ok(competition.editions(user(), false, organizationId, null, limit, cursor));
    }

    @GetMapping(ADMIN_POINTS + "/competition-editions")
    ResponseEntity<PageResult<CompetitionClaims.EditionDetail>> editions(@RequestParam String organizationId, @RequestParam(required = false) String keyword,
                               @RequestParam(defaultValue = "50") int limit, @RequestParam(required = false) String cursor) {
        return ok(competition.editions(admin(), true, organizationId, keyword, limit, cursor));
    }

    @GetMapping(MY_CLAIMS)
    ResponseEntity<PageResult<CompetitionClaims.ClaimDetail>> myClaims(@RequestParam(defaultValue = "50") int limit, @RequestParam(required = false) String cursor) {
        return ok(competition.claims(user(), false, null, limit, cursor));
    }

    @PostMapping(MY_CLAIMS)
    ResponseEntity<?> create(@RequestHeader(KEY) String key, @RequestBody JsonNode body) {
        var result = competition.create(user(), key, body);
        return created(MY_CLAIMS + "/" + result.path("claimId").asText(), result);
    }

    @GetMapping(MY_CLAIMS + "/{claimId}")
    ResponseEntity<CompetitionClaims.ClaimDetail> myClaim(@PathVariable String claimId) {
        return ok(competition.claim(user(), false, claimId));
    }

    @PostMapping(MY_CLAIMS + "/{claimId}:close")
    ResponseEntity<?> close(@PathVariable String claimId, @RequestHeader(KEY) String key, @RequestBody JsonNode body) {
        return ok(competition.close(user(), claimId, key, body));
    }

    @GetMapping(CLAIMS)
    ResponseEntity<PageResult<CompetitionClaims.ClaimDetail>> claims(@RequestParam(required = false) String organizationId, @RequestParam(defaultValue = "50") int limit,
                             @RequestParam(required = false) String cursor) {
        return ok(competition.claims(admin(), true, organizationId, limit, cursor));
    }

    @GetMapping(CLAIMS + "/{claimId}")
    ResponseEntity<CompetitionClaims.ClaimDetail> claim(@PathVariable String claimId) {
        return ok(competition.claim(admin(), true, claimId));
    }

    @PostMapping(CLAIMS + "/{claimId}/decisions")
    ResponseEntity<?> review(@PathVariable String claimId, @RequestHeader(KEY) String key, @RequestBody JsonNode body) {
        return ok(competition.review(admin(), claimId, key, body));
    }

    @GetMapping(CLAIMS + "/{claimId}/files/{fileId}/access")
    ResponseEntity<?> access(@PathVariable String claimId, @PathVariable String fileId) {
        var access = competition.fileAccess(admin(), claimId, fileId);
        return ok(cn.jualn.miniapp.module.points.web.material.PointFileVO.access(access));
    }

    @GetMapping(RECORDS)
    ResponseEntity<PageResult<CompetitionClaims.CompetitionRecordDetail>> records(@RequestParam(required = false) String organizationId, @RequestParam(required = false) String personId,
                              @RequestParam(required = false) String editionId, @RequestParam(defaultValue = "50") int limit,
                              @RequestParam(required = false) String cursor) {
        return ok(competition.records(admin(), organizationId, personId, editionId, limit, cursor));
    }

    @GetMapping(RECORDS + "/{recordId}")
    ResponseEntity<CompetitionClaims.CompetitionHistory> record(@PathVariable String recordId) {
        return ok(competition.record(admin(), recordId));
    }

    @PostMapping(RECORDS + "/{recordId}/decisions")
    ResponseEntity<?> correct(@PathVariable String recordId, @RequestHeader(KEY) String key, @RequestBody JsonNode body) {
        return ok(competition.correct(admin(), recordId, key, body));
    }
}
