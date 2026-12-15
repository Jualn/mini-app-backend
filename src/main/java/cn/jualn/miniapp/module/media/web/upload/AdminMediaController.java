package cn.jualn.miniapp.module.media.web.upload;

import cn.jualn.miniapp.module.media.service.upload.MediaUploadCredentials;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.web.HttpResponses;
import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.module.authorization.support.AuthorizationPermissions;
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

    private final MediaUploadCredentials credentials;

    @PostMapping("/official-content-upload-credentials")
    public OfficialUploadResponse getOfficialContentUploadCredential(
            @Valid @RequestBody AdminMediaUploadCredentialRequest request) {
        AdminStpUtil.STP_LOGIC.checkPermission(AuthorizationPermissions.MEDIA_WRITE);
        return new OfficialUploadResponse(200, UploadCredentialResponse.from(
                credentials.generateAdminUploadCredential(TargetType.OFFICIAL_CONTENT, request.getFileNames(),
                        AdminStpUtil.STP_LOGIC.getLoginIdAsLong())));
    }

    public record OfficialUploadResponse(int code, UploadCredentialResponse data) { }

    @PostMapping("/activity-upload-credentials")
    public ResponseEntity<UploadCredentialResponse> getActivityUploadCredential(
            @Valid @RequestBody AdminMediaUploadCredentialRequest request) {
        AdminStpUtil.STP_LOGIC.checkLogin();
        return HttpResponses.noStore(UploadCredentialResponse.from(
                credentials.generateAdminUploadCredential(TargetType.ACTIVITY, request.getFileNames(),
                        AdminStpUtil.STP_LOGIC.getLoginIdAsLong())));
    }
    @PostMapping("/public-event-upload-credentials")
    public ResponseEntity<UploadCredentialResponse> getPublicEventUploadCredential(
            @Valid @RequestBody AdminMediaUploadCredentialRequest request) {
        AdminStpUtil.STP_LOGIC.checkPermission(AuthorizationPermissions.PUBLIC_EVENT_EDIT);
        return HttpResponses.noStore(UploadCredentialResponse.from(
                credentials.generateAdminUploadCredential(TargetType.EXAM, request.getFileNames(),
                        AdminStpUtil.STP_LOGIC.getLoginIdAsLong())));
    }
}
