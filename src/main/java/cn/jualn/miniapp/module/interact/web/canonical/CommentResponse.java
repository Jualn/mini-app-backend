package cn.jualn.miniapp.module.interact.web.canonical;

import cn.jualn.miniapp.common.time.PlatformTime;
import cn.jualn.miniapp.module.comment.service.article.ArticleCommentDetail;
import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record CommentResponse(String id, String targetType, String targetId, String content, Author author,
                              String createdAt, String parentId, String replyToCommentId,
                              long likeCount, boolean liked, long replyCount) {
    public record Author(String userId, String nickname, @JsonInclude(JsonInclude.Include.ALWAYS) String avatarUrl) {}

    static CommentResponse from(ArticleCommentDetail comment) {
        var author = comment.author();
        return new CommentResponse(comment.id().toString(), "ARTICLE", comment.articleId().toString(), comment.content(),
                new Author(author.getId().toString(), author.getNickname(), author.getAvatarUrl()),
                PlatformTime.formatBusinessIso(comment.createdAt()), wireId(comment.parentId()),
                wireId(comment.replyToCommentId()), comment.likeCount(), comment.liked(), comment.replyCount());
    }

    private static String wireId(Long id) {
        return id == null ? null : id.toString();
    }
}
