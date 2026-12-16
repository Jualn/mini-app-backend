package cn.jualn.miniapp.module.interact.web.canonical;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.web.ResourceLookupIds;
import cn.jualn.miniapp.common.web.StrictJsonFields;
import cn.jualn.miniapp.module.article.service.interaction.ArticleInteractions;
import cn.jualn.miniapp.module.comment.service.access.CommentTargetAccess;
import cn.jualn.miniapp.module.comment.service.article.ArticleComments;
import cn.jualn.miniapp.module.interact.service.count.InteractionCounts;
import cn.jualn.miniapp.module.interact.service.like.InteractionLikeQueries;
import cn.jualn.miniapp.module.interact.service.like.InteractionLikes;
import cn.jualn.miniapp.module.interact.service.share.InteractionShares;
import cn.jualn.miniapp.module.interact.service.view.InteractionViews;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.net.URI;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/v1/interaction-targets/{targetType}/{targetId}")
public class CanonicalInteractionController {
    private final InteractionCounts interactionCounts;
    private final InteractionLikeQueries interactionLikeQueries;
    private final InteractionLikes interactionLikes;
    private final InteractionShares interactionShares;
    private final InteractionViews interactionViews;
    private final ArticleInteractions articles;
    private final ArticleComments comments;
    private final CommentTargetAccess targets;

    public record LikeResponse(boolean liked, long likeCount) {}
    public record StatisticsResponse(long viewCount, long likeCount, long commentCount, long shareCount) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CommentPageResponse(List<CommentResponse> items, String nextCursor) {}

    @GetMapping("/like")
    public ResponseEntity<LikeResponse> like(@PathVariable String targetType, @PathVariable("targetId") String resourceId) {
        long targetId = ResourceLookupIds.path(resourceId);
        var type = likeType(targetType, targetId);
        return response(new LikeResponse(interactionLikeQueries.isLiked(type, targetId),
                interactionCounts.getLikeCount(type, targetId)));
    }

    @PutMapping("/like")
    public ResponseEntity<LikeResponse> setLike(@PathVariable String targetType, @PathVariable("targetId") String resourceId) {
        long targetId = ResourceLookupIds.path(resourceId);
        var type = likeType(targetType, targetId);
        interactionLikes.like(type, targetId);
        return response(new LikeResponse(true, interactionCounts.getLikeCount(type, targetId)));
    }

    @DeleteMapping("/like")
    public ResponseEntity<LikeResponse> removeLike(@PathVariable String targetType, @PathVariable("targetId") String resourceId) {
        long targetId = ResourceLookupIds.path(resourceId);
        var type = likeType(targetType, targetId);
        interactionLikes.unlike(type, targetId);
        return response(new LikeResponse(false, interactionCounts.getLikeCount(type, targetId)));
    }

    @GetMapping("/comments")
    public ResponseEntity<CommentPageResponse> list(@PathVariable String targetType,
            @PathVariable("targetId") String resourceId, @RequestParam(required = false) String parentId,
            @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "20") int pageSize) {
        long targetId = articleId(targetType, resourceId);
        var page = comments.list(targetId, ResourceLookupIds.optionalQuery(parentId), cursor, pageSize);
        return response(new CommentPageResponse(page.items().stream().map(CommentResponse::from).toList(), page.nextCursor()));
    }

    @PostMapping("/comments")
    public ResponseEntity<CommentResponse> create(@PathVariable String targetType,
            @PathVariable("targetId") String resourceId, @RequestBody CanonicalCommentRequest request) {
        long targetId = articleId(targetType, resourceId);
        var value = comments.create(targetId, request.command());
        return ResponseEntity.created(URI.create("/v1/interaction-targets/ARTICLE/" + targetId + "/comments/" + value.id()))
                .cacheControl(CacheControl.noStore()).body(CommentResponse.from(value));
    }

    @DeleteMapping("/comments/{commentId}")
    public ResponseEntity<Void> delete(@PathVariable String targetType, @PathVariable("targetId") String resourceId,
            @PathVariable("commentId") String commentResourceId) {
        long targetId = articleId(targetType, resourceId);
        long commentId = ResourceLookupIds.path(commentResourceId);
        comments.delete(targetId, commentId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/shares")
    public ResponseEntity<StatisticsResponse> share(@PathVariable String targetType,
            @PathVariable("targetId") String resourceId, @RequestBody CanonicalShareRequest request) {
        long targetId = articleId(targetType, resourceId);
        interactionShares.share(TargetType.ARTICLE, targetId, "WECHAT_FRIEND".equals(request.platform()) ? 1 : 2);
        return response(statistics(targetId));
    }

    @PostMapping("/views")
    public ResponseEntity<StatisticsResponse> view(@PathVariable String targetType, @PathVariable("targetId") String resourceId) {
        long targetId = articleId(targetType, resourceId);
        interactionViews.view(TargetType.ARTICLE, targetId);
        return response(statistics(targetId));
    }

    private TargetType likeType(String type, long id) {
        if ("ARTICLE".equals(type)) {
            articles.assertPublic(id);
            return TargetType.ARTICLE;
        }
        if ("COMMENT".equals(type)) {
            targets.requireArticle(id, false);
            return TargetType.COMMENT;
        }
        StrictJsonFields.invalid("#/targetType", "Invalid interaction target");
        throw new IllegalStateException();
    }

    private static long articleId(String type, String resourceId) {
        long targetId = ResourceLookupIds.path(resourceId);
        if (!"ARTICLE".equals(type)) StrictJsonFields.invalid("#/targetType", "Article target required");
        return targetId;
    }

    private StatisticsResponse statistics(long targetId) {
        var counts = articles.statistics(targetId);
        return new StatisticsResponse(counts.viewCount(), counts.likeCount(), counts.commentCount(), counts.shareCount());
    }

    private <T> ResponseEntity<T> response(T value) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(value);
    }
}
