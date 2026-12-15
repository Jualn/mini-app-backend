package cn.jualn.miniapp.module.media.api;

import cn.jualn.miniapp.module.media.model.attachment.AdminAttachmentRead;
import java.util.*;

/** Access decisions for reusable and administrative media representations. */
public interface MediaAccess {
    List<AdminAttachmentRead> readAdminAttachments(List<Long> ids, long actor);
    void authorizeAdminAttachmentRead(Long attachmentId, long actor);
    void authorizeReusableRead(Long attachmentId,long actor);
    void authorizeArticleMedia();
}
