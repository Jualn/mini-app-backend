package cn.jualn.miniapp.module.post.api;

import cn.jualn.miniapp.module.media.model.attachment.AttachmentDeclaration;
import java.util.List;

public interface PostSafetyChecks {
    void check(long userId, long postId, String text, List<AttachmentDeclaration> media);
}
