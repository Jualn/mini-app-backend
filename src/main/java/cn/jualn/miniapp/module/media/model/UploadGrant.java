package cn.jualn.miniapp.module.media.model;

import java.time.LocalDateTime;
import java.util.List;

/** Short-lived grant for the ordered set of authorized upload keys. Never persist or log credentials. */
public record UploadGrant(String bucket, String region, List<String> objectKeys, String uploadUrl, String fileUrl,
                          LocalDateTime expireAt, String tmpSecretId, String tmpSecretKey, String sessionToken,
                          Long expiredTime, String customDomain) {
    public UploadGrant {
        objectKeys = objectKeys == null ? null : List.copyOf(objectKeys);
    }


    @Override public String toString() { return "UploadGrant[redacted]"; }
}
