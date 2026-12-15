package cn.jualn.miniapp.module.post.service.author;

import cn.jualn.miniapp.module.media.model.attachment.AttachmentDeclaration;
import cn.jualn.miniapp.module.media.enums.MediaType;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Optional declaration properties are omitted, while title/category null remain explicit.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record EditablePostAttachment(MediaType type, String objectKey, String url, String originalName,
                                    Integer sortOrder) {
    public AttachmentDeclaration input() {
        return AttachmentDeclaration.builder().type(type).objectKey(objectKey).url(url).originalName(originalName).sortOrder(sortOrder).build();
    }
}
