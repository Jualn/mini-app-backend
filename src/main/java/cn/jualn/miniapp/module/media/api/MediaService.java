package cn.jualn.miniapp.module.media.api;

import cn.jualn.miniapp.module.media.model.ProfileMediaSnapshot;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentDeclaration;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentLink;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentMetadata;
import cn.jualn.miniapp.module.media.model.attachment.ReplaceAttachments;
import cn.jualn.miniapp.common.enums.TargetType;
import java.util.*;
/** Media preparation and lifecycle writes. The caller owns subject authorization. */
public interface MediaService {
    List<AttachmentDeclaration> prepareAttachments(TargetType targetType, Long targetId, List<AttachmentDeclaration> items);

    List<AttachmentDeclaration> prepareNewAttachments(TargetType type,List<AttachmentDeclaration> items);

    String prepareOwnedImage(TargetType type,String key);

    ProfileMediaSnapshot prepareProfileSnapshot(String objectKey);

    /** Preserve resource identity while applying the authorized complete attachment declaration. */
    void replaceAttachments(ReplaceAttachments replacement);

    /** Retired unkeyed operation: always rejects writes. Use AttachmentRegistrationService. */
    @Deprecated
    AttachmentMetadata registerAttachment(String kind, String name, String url, Long operatorId);

    void replaceAttachmentLinks(TargetType targetType, Long targetId, List<AttachmentLink> links);

    String resolveOwnedUploadUrl(TargetType targetType, String objectKey);

    /** Bind verified pending uploads in the caller's business transaction. */
    void bindPendingUploads(TargetType targetType, Long targetId, Collection<String> objectKeys);

    /** Persist deletion intent in the business transaction; the cleanup worker performs remote deletion. */
    void deleteObjectsAfterCommit(Collection<String> objectKeys, TargetType targetType, Long targetId);
}
