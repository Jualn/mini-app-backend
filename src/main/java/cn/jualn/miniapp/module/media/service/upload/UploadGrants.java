package cn.jualn.miniapp.module.media.service.upload;

import cn.jualn.miniapp.module.media.model.UploadGrant;
import cn.jualn.miniapp.third.cos.dto.CosUploadCredentialDTO;

/** Copies provider credentials into the stable application grant without exposing the COS DTO. */
public final class UploadGrants {
    private UploadGrants() {}

    public static UploadGrant from(CosUploadCredentialDTO credential) {
        return new UploadGrant(credential.getBucket(), credential.getRegion(), credential.getObjectKeys(),
                credential.getUploadUrl(), credential.getFileUrl(), credential.getExpireAt(), credential.getTmpSecretId(),
                credential.getTmpSecretKey(), credential.getSessionToken(), credential.getExpiredTime(),
                credential.getCustomDomain());
    }
}
