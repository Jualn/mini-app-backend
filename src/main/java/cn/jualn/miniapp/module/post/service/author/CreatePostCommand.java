package cn.jualn.miniapp.module.post.service.author;

import cn.jualn.miniapp.module.media.model.attachment.AttachmentDeclaration;
import cn.jualn.miniapp.module.post.model.PostType;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreatePostCommand {

    /**
     * 帖子标题，可为空。
     */
    private String title;
    @Builder.Default
    private PostType postType = PostType.NORMAL;
    private Long categoryId;
    private List<Long> topicIds;

    /**
     * 帖子正文。
     */
    private String content;

    /**
     * 帖子图片 URL 列表，最多 9 张。
     */
    private List<AttachmentDeclaration> attachmentItems;
}
