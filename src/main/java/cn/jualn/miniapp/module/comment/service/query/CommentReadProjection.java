package cn.jualn.miniapp.module.comment.service.query;

import cn.jualn.miniapp.module.comment.entity.Comment;
import cn.jualn.miniapp.module.user.bo.UserSimpleBO;
import java.util.List;
import java.util.Map;
import org.mapstruct.*;

@Mapper(componentModel = "spring")
public interface CommentReadProjection {
    @Mapping(target = "author", expression = "java(mapUserSimple(comment.getUserId(),context.getUserMap()))")
    @Mapping(target = "liked", expression = "java(mapLiked(comment.getId(), context.getLikedMap()))")
    @Mapping(target = "likeCount", expression = "java(mapLikedCount(comment.getId(), context.getLikeCountMap()))")
    @Mapping(target = "previewReplies", expression = "java(mapPreviewReplies(comment.getId(), context.getPreviewRepliesMap()))")
    @Mapping(target = "replyPermission", ignore = true)
    @Mapping(target = "kind", ignore = true)
    @Mapping(target = "mentorAnswer", ignore = true)
    CommentSummary summary(Comment comment, @Context CommentReadContext context);

    @Mapping(target = "author", expression = "java(mapUserSimple(comment.getUserId(),context.getUserMap()))")
    @Mapping(target = "replyToUser", expression = "java(mapReplyUserSimple(comment.getReplyToUid(),context.getReplyUserMap()))")
    @Mapping(target = "liked", expression = "java(mapLiked(comment.getId(), context.getLikedMap()))")
    @Mapping(target = "likeCount", expression = "java(mapLikedCount(comment.getId(), context.getLikeCountMap()))")
    @Mapping(target = "replyPermission", ignore = true)
    @Mapping(target = "kind", ignore = true)
    ReplySummary reply(Comment comment, @Context CommentReadContext context);

    List<CommentSummary> summaries(List<Comment> comments, @Context CommentReadContext context);

    List<ReplySummary> replies(List<Comment> comments, @Context CommentReadContext context);

    default UserSimpleBO mapUserSimple(Long userId, @Context Map<Long, UserSimpleBO> userMap) {
        return userMap.getOrDefault(userId, null);
    }

    default UserSimpleBO mapReplyUserSimple(Long replyUserId, @Context Map<Long, UserSimpleBO> replyUserMap) {
        return replyUserMap.getOrDefault(replyUserId, null);
    }

    default Boolean mapLiked(Long id, @Context Map<Long, Boolean> likedMap) {
        return likedMap.getOrDefault(id, false);
    }

    default Integer mapLikedCount(Long id, @Context Map<Long, Integer> likeCountMap) {
        return likeCountMap.getOrDefault(id, 0);
    }

    default List<ReplySummary> mapPreviewReplies(Long id, @Context Map<Long, List<ReplySummary>> previewRepliesMap) {
        return previewRepliesMap.getOrDefault(id, List.of());
    }

}
