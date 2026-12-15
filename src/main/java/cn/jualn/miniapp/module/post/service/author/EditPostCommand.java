package cn.jualn.miniapp.module.post.service.author;

import cn.jualn.miniapp.module.media.model.attachment.AttachmentDeclaration;
import java.util.List;
import java.util.Set;

public record EditPostCommand(String title, String content, Long categoryId, List<Long> topicIds,
                         List<AttachmentDeclaration> attachmentItems, Set<String> fields) {
}
