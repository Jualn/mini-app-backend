package cn.jualn.miniapp.module.points.web.hours;

import cn.jualn.miniapp.module.points.model.PointsPage.PageResult;

import cn.jualn.miniapp.module.points.service.hours.ServiceHoursProposals;
import cn.jualn.miniapp.module.media.api.points.PointMaterial;
import cn.jualn.miniapp.module.points.service.material.PointsMaterialIntake;
import cn.jualn.miniapp.module.points.web.material.PointFileRequests;
import cn.jualn.miniapp.module.points.web.material.PointFileVO;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import static cn.jualn.miniapp.module.points.web.PointsHttp.*;

@RestController
@RequiredArgsConstructor
public class ServiceProposalController {
    private static final String MINE = MY_POINTS + "/service-proposals";
    private static final String MANAGED = ADMIN_POINTS + "/service-proposals";
    private final ServiceHoursProposals proposals;
    private final PointsMaterialIntake materials;

    @GetMapping(MINE)
    ResponseEntity<PageResult<ServiceHoursProposals.ProposalDetail>> mine(@RequestParam(required = false) String status, @RequestParam(defaultValue = "50") int limit,
                           @RequestParam(required = false) String cursor) {
        return ok(proposals.list(user(), false, null, status, limit, cursor));
    }

    @PostMapping(MINE)
    ResponseEntity<JsonNode> create(@RequestHeader(KEY) String key, @RequestBody JsonNode body) {
        var response = proposals.create(user(), key, body);
        return created(MINE + "/" + response.path("proposalId").asText(), response);
    }

    @GetMapping(MINE + "/{proposalId}")
    ResponseEntity<ServiceHoursProposals.ProposalDetail> myProposal(@PathVariable String proposalId) {
        return ok(proposals.get(user(), false, proposalId));
    }

    @PostMapping(MINE + "/{proposalId}:close")
    ResponseEntity<JsonNode> close(@PathVariable String proposalId, @RequestHeader(KEY) String key,
                             @RequestBody JsonNode body) {
        return ok(proposals.close(user(), proposalId, key, body));
    }

    @GetMapping(MANAGED)
    ResponseEntity<PageResult<ServiceHoursProposals.ProposalDetail>> managed(@RequestParam(required = false) String organizationId,
                              @RequestParam(required = false) String status, @RequestParam(defaultValue = "50") int limit,
                              @RequestParam(required = false) String cursor) {
        return ok(proposals.list(admin(), true, organizationId, status, limit, cursor));
    }

    @GetMapping(MANAGED + "/{proposalId}")
    ResponseEntity<ServiceHoursProposals.ProposalDetail> proposal(@PathVariable String proposalId) {
        return ok(proposals.get(admin(), true, proposalId));
    }

    @PostMapping(MANAGED + "/{proposalId}/decisions")
    ResponseEntity<JsonNode> decide(@PathVariable String proposalId, @RequestHeader(KEY) String key,
                              @RequestBody JsonNode body) {
        return ok(proposals.review(admin(), proposalId, key, body));
    }

    @GetMapping(MANAGED + "/{proposalId}/files/{fileId}/access")
    ResponseEntity<PointFileVO.Access> reviewAccess(@PathVariable String proposalId, @PathVariable String fileId) {
        return ok(PointFileVO.access(proposals.reviewFile(admin(), proposalId, fileId)));
    }

    @PostMapping(MY_POINTS + "/file-upload-credentials")
    ResponseEntity<PointFileVO.Credentials> upload(@RequestHeader(KEY) String key, @RequestBody PointFileRequests.UploadRequest body) {
        long actor = user();
        var declarations = body.files() == null ? null : body.files().stream()
                .map(file -> file == null ? null : new PointMaterial.Declaration(file.fileName(), file.kind(), file.contentType(), file.sizeBytes()))
                .toList();
        var credentials = materials.upload(actor, declarations, key);
        return ok(PointFileVO.credentials(credentials));
    }

    @PostMapping(MY_POINTS + "/files")
    ResponseEntity<PointFileVO.File> register(@RequestHeader(KEY) String key, @RequestBody PointFileRequests.RegisterRequest body) {
        long actor = user();
        var file = materials.register(actor, body.uploadId(), body.fileIndex(), key);
        return created(MY_POINTS + "/files/" + file.fileId(), PointFileVO.file(file));
    }

    @GetMapping(MY_POINTS + "/files/{fileId}")
    ResponseEntity<PointFileVO.ProposalFile> file(@PathVariable String fileId) {
        return ok(PointFileVO.proposalFile(proposals.file(user(), fileId)));
    }

    @GetMapping(MY_POINTS + "/files/{fileId}/access")
    ResponseEntity<PointFileVO.Access> access(@PathVariable String fileId) {
        return ok(PointFileVO.access(proposals.fileAccess(user(), fileId)));
    }
}
