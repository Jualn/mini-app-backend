package cn.jualn.miniapp.module.post.service.query;

import cn.jualn.miniapp.module.media.model.attachment.AttachmentSummary;
import cn.jualn.miniapp.module.post.entity.Post;
import cn.jualn.miniapp.module.post.model.PostDetail;
import cn.jualn.miniapp.module.post.model.PostSummary;
import cn.jualn.miniapp.module.user.model.UserBrief;
import java.util.List;
import java.util.Map;
import org.mapstruct.Context;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface PostProjectionMapper {

    @Mapping(target = "author", ignore = true)
    @Mapping(target = "attachments", ignore = true)
    @Mapping(target = "category", ignore = true)
    @Mapping(target = "topics", ignore = true)
    @Mapping(target = "qaSummary", ignore = true)
    @Mapping(target = "commentPermission", ignore = true)
    @Mapping(target = "liked", ignore = true)
    PostDetail toDetail(Post post);

    @Mapping(target = "author", expression = "java(mapUserSimple(post.getUserId(), context.getUserMap()))")
    @Mapping(target = "liked", expression = "java(mapLiked(post.getId(), context.getLikedMap()))")
    @Mapping(target = "likeCount", expression = "java(mapLikeCount(post.getId(), context.getLikeCountMap()))")
    @Mapping(target = "viewCount", expression = "java(mapViewCount(post.getId(), context.getViewCountMap()))")
    @Mapping(target = "attachments", expression = "java(mapAttachments(post.getId(), context.getAttachmentMap()))")
    @Mapping(target = "category", ignore = true)
    @Mapping(target = "topics", ignore = true)
    @Mapping(target = "qaSummary", ignore = true)
    @Mapping(target = "commentPermission", ignore = true)
    PostSummary toSummary(Post post, @Context PostListContext context);

    List<PostSummary> toSummaries(List<Post> posts, @Context PostListContext context);

    default UserBrief mapUserSimple(Long userId, @Context Map<Long, UserBrief> userMap) {
        return userMap.getOrDefault(userId, null);
    }

    default Boolean mapLiked(Long postId, @Context Map<Long, Boolean> likedMap) {
        return likedMap.getOrDefault(postId, false);
    }

    default Integer mapLikeCount(Long postId, @Context Map<Long, Integer> likeCountMap) {
        return likeCountMap.getOrDefault(postId, 0);
    }

    default Integer mapViewCount(Long postId, @Context Map<Long, Integer> viewCountMap) {
        return viewCountMap.getOrDefault(postId, 0);
    }

    default List<AttachmentSummary> mapAttachments(Long postId, @Context Map<Long, List<AttachmentSummary>> attachmentMap) {
        return attachmentMap.getOrDefault(postId, List.of());
    }
}
