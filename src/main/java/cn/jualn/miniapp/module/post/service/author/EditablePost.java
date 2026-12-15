package cn.jualn.miniapp.module.post.service.author;

import java.util.List;

public record EditablePost(Long id, String postType, String title, String content,
                             List<EditablePostAttachment> attachmentItems, Long categoryId, List<Long> topicIds) {
}
