package cn.jualn.miniapp.module.points.web.material;

import cn.jualn.miniapp.module.points.model.application.ApplicationAction;

import cn.jualn.miniapp.module.media.api.points.PointMaterial;
import cn.jualn.miniapp.module.points.service.application.PointsDependencies;
import cn.jualn.miniapp.module.points.service.material.PointsPrivateMaterials;
import cn.jualn.miniapp.module.points.service.application.PointsService;
import cn.jualn.miniapp.module.points.service.application.PointApplicationMaterials;
import cn.jualn.miniapp.module.points.service.application.PointApplicationQueries;
import cn.jualn.miniapp.module.points.web.material.PointFileVO;

import java.net.URI;

import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;

import static cn.jualn.miniapp.module.points.model.PointsProblems.forbidden;

/** Historical integer-points adapter retained for pre-cutover fixtures. */
@RequiredArgsConstructor
public class PointsFileController {
    private final PointApplicationMaterials points;
    private final PointApplicationQueries applications;
    private final PointsDependencies dependencies;
    private final PointsPrivateMaterials materials;

    @PostMapping("/v1/users/me/points/file-upload-credentials")
    public ResponseEntity<PointFileVO.Credentials> upload(@RequestBody PointFileRequests.UploadRequest body, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        long user = dependencies.actor(ApplicationAction.CREATE);
        PointsService.validateKey(key);
        if (!applications.eligibility().eligible()) throw forbidden("ineligible");
        var declaration = body.files().stream().map(f -> new PointMaterial.Declaration(f.fileName(), f.kind(), f.contentType(), f.sizeBytes())).toList();
        return ok(PointFileVO.credentials(materials.upload(user, declaration, key)));
    }

    @PostMapping("/v1/users/me/points/files")
    public ResponseEntity<PointFileVO.File> register(@RequestBody PointFileRequests.RegisterRequest body, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        long user = dependencies.actor(ApplicationAction.MY_READ);
        PointsService.validateKey(key);
        var result = materials.register(user, body.uploadId(), body.fileIndex(), key);
        return ResponseEntity.created(URI.create("/v1/users/me/points/files/" + result.fileId())).cacheControl(CacheControl.noStore()).body(PointFileVO.file(result));
    }

    @GetMapping("/v1/users/me/points/files/{fileId}")
    public ResponseEntity<PointFileVO.File> file(@PathVariable String fileId) {
        return ok(PointFileVO.file(points.myFile(fileId)));
    }

    @GetMapping("/v1/users/me/points/files/{fileId}/access")
    public ResponseEntity<PointFileVO.Access> access(@PathVariable String fileId) {
        return ok(PointFileVO.access(points.myFileAccess(fileId)));
    }

    @GetMapping("/v1/admin/points/files/{fileId}/access")
    public ResponseEntity<PointFileVO.Access> review(@PathVariable String fileId) {
        long actor = dependencies.actor(ApplicationAction.MATERIAL_READ);
        var file = materials.bound(fileId);
        return ok(PointFileVO.access(points.reviewFileAccess(actor, fileId, file.applicationId(), file.ownerUserId())));
    }

    private static <T> ResponseEntity<T> ok(T value) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(value);
    }
}
