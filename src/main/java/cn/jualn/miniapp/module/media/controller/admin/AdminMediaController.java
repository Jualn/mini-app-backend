package cn.jualn.miniapp.module.media.controller.admin;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.web.HttpResponses;
import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.module.authorization.support.AuthorizationPermissions;
import cn.jualn.miniapp.module.media.dto.admin.AdminMediaUploadCredentialRequest;
import cn.jualn.miniapp.module.media.service.MediaService;
import cn.jualn.miniapp.third.cos.dto.CosUploadCredentialDTO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/v1/admin/media")
public class AdminMediaController {

    private final MediaService mediaService;

    @PostMapping("/official-content-upload-credentials")
    public UploadCredentials getOfficialContentUploadCredential(
            @Valid @RequestBody AdminMediaUploadCredentialRequest request) {
        AdminStpUtil.STP_LOGIC.checkPermission("media:write");
        return new UploadCredentials(200, mediaService.generateAdminUploadCredential(TargetType.OFFICIAL_CONTENT, request.getFileNames(),
                AdminStpUtil.STP_LOGIC.getLoginIdAsLong()));
    }

    public record UploadCredentials(int code, CosUploadCredentialDTO data) { }

    @PostMapping("/activity-upload-credentials")
    public ResponseEntity<CosUploadCredentialDTO> getActivityUploadCredential(
            @Valid @RequestBody AdminMediaUploadCredentialRequest request) {
        AdminStpUtil.STP_LOGIC.checkPermission(AuthorizationPermissions.ACTIVITY_EDIT);
        return HttpResponses.noStore(mediaService.generateAdminUploadCredential(TargetType.ACTIVITY, request.getFileNames(),
                AdminStpUtil.STP_LOGIC.getLoginIdAsLong()));
    }
    @PostMapping("/public-event-upload-credentials")
    public ResponseEntity<CosUploadCredentialDTO> getPublicEventUploadCredential(
            @Valid @RequestBody AdminMediaUploadCredentialRequest request) {
        AdminStpUtil.STP_LOGIC.checkPermission(AuthorizationPermissions.PUBLIC_EVENT_EDIT);
        return HttpResponses.noStore(mediaService.generateAdminUploadCredential(TargetType.EXAM, request.getFileNames(),
                AdminStpUtil.STP_LOGIC.getLoginIdAsLong()));
    }
}
