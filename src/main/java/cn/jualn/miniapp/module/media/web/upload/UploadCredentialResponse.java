package cn.jualn.miniapp.module.media.web.upload;

import cn.jualn.miniapp.module.media.model.UploadGrant;

import java.time.LocalDateTime;
import java.util.List;

/** Existing generic upload response. Article has a separate, smaller contract with numeric epoch seconds. */
public record UploadCredentialResponse(String bucket, String region, List<String> objectKeys,
                                       String uploadUrl, String fileUrl, LocalDateTime expireAt,
                                       String tmpSecretId, String tmpSecretKey, String sessionToken,
                                       Long expiredTime, String customDomain) {
    static UploadCredentialResponse from(UploadGrant grant) {
        return new UploadCredentialResponse(grant.bucket(), grant.region(), grant.objectKeys(), grant.uploadUrl(),
                grant.fileUrl(), grant.expireAt(), grant.tmpSecretId(), grant.tmpSecretKey(), grant.sessionToken(),
                grant.expiredTime(), grant.customDomain());
    }

    @Override public String toString() { return "UploadCredentialResponse[redacted]"; }
}
