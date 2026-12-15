package cn.jualn.miniapp.module.post.service;

import cn.jualn.miniapp.module.media.bo.AttachmentItemBO;
import cn.jualn.miniapp.module.media.enums.MediaType;
import cn.jualn.miniapp.module.post.PostProblems;
import cn.jualn.miniapp.module.post.PostType;
import cn.jualn.miniapp.module.post.bo.PostCreateBO;

import java.util.List;
import java.util.Set;

/** Shared composition rules. Validation of references and ownership remains with the respective owners. */
public final class PostContentRules {
    private static final Set<MediaType> ALLOWED_MEDIA =
            Set.of(MediaType.URL, MediaType.IMAGE, MediaType.PDF, MediaType.WORD);
    private PostContentRules() { }

    public static void validate(String content, List<AttachmentItemBO> media) {
        if (!hasContent(content, media, true)) {
            throw PostProblems.invalid("content", "INVALID_VALUE", "Provide text or at least one valid image");
        }
    }

    public static void validateCreation(PostCreateBO command) {
        var media = command.getAttachmentItems();
        if (!hasContent(command.getContent(), media, command.getPostType() == PostType.NORMAL)
                || (command.getTitle() != null && command.getTitle().length() > 128)) {
            throw PostProblems.invalid("content", "INVALID_VALUE", "Invalid post content");
        }
        if (command.getPostType() == null) {
            throw PostProblems.invalid("postType", "INVALID_VALUE", "Unsupported post type");
        }
        if (media != null && (media.size() > 9 || unsupportedMedia(media))) {
            throw PostProblems.invalid("attachmentItems", "INVALID_VALUE", "Unsupported Post attachments");
        }
    }

    static boolean unsupportedMedia(List<AttachmentItemBO> media) {
        return media.stream().anyMatch(item -> item == null || item.getType() == null
                || !ALLOWED_MEDIA.contains(item.getType()));
    }

    private static boolean hasContent(String content, List<AttachmentItemBO> media, boolean allowImageOnly) {
        return content != null && content.length() <= 5000 && (!content.isBlank()
                || allowImageOnly && media != null && media.stream().anyMatch(
                        item -> item != null && item.getType() == MediaType.IMAGE));
    }
}
