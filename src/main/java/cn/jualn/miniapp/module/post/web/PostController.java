package cn.jualn.miniapp.module.post.web;

import cn.jualn.miniapp.common.result.PageResult;
import cn.jualn.miniapp.common.web.HttpResponses;
import cn.jualn.miniapp.module.media.api.MediaService;
import cn.jualn.miniapp.module.post.PostProblems;
import cn.jualn.miniapp.module.post.model.PostSummary;
import cn.jualn.miniapp.module.post.model.VersionedPostValue;
import cn.jualn.miniapp.module.post.service.author.PostEditingService;
import cn.jualn.miniapp.module.post.service.author.PostService;
import cn.jualn.miniapp.module.post.service.community.CommunityPost;
import cn.jualn.miniapp.module.post.service.query.PostQueries;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

/**
 * 帖子广场接口。
 */
@Validated
@RestController
@RequestMapping("/v1/post")
@RequiredArgsConstructor
public class PostController {

    private final PostService postService;
    private final cn.jualn.miniapp.module.post.service.community.PostCommunityService community;
    private final PostQueries queries;
    private final MediaService media;
    private final PostConverter postConverter;
    private final PostEditingService editing;
    private final cn.jualn.miniapp.module.post.service.growth.GrowthRecordAccess growthAccess;
    private final cn.jualn.miniapp.module.post.service.growth.GrowthRecordService growth;

    /**
     * 发布帖子。
     *
     * @param request 创建请求
     * @return 新帖子列表 BO
     */
    @PostMapping
    public ResponseEntity<CreationResult> createPost(@Valid @RequestBody PostCreateRequest request,
            @RequestHeader(value="Idempotency-Key",required=false) String key) {
        var command = postConverter.toCreateCommand(request);
        if (cn.jualn.miniapp.common.web.MobileWebRequest.active()
                && command.getPostType() != cn.jualn.miniapp.module.post.model.PostType.MENTOR_QA)
            throw new cn.jualn.miniapp.common.exception.ContractProblemException(org.springframework.http.HttpStatus.FORBIDDEN,
                    "/problems/forbidden", "Only mentor questions are available to this Web session");
        var submission = community.create(command, key);
        var post = postConverter.toDetailResponse(community.mine(submission.id()).post());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .location(URI.create("/v1/users/me/posts/" + submission.id()))
                .body(new CreationResult(post, submission));
    }
    public record CreationResult(@JsonUnwrapped PostDetailResponse post, CommunityPost.Submission submission) { }

    /**
     * 帖子广场分页列表。
     *
     * @param query 分页查询参数
     * @return 帖子分页结果
     */
    @GetMapping
    public ResponseEntity<PageResult<PostSummary>> pagePost(@Valid PostPageRequest query) {
        return HttpResponses.noStore(queries.pagePost(postConverter.toFeedQuery(query)));
    }

    /**
     * 用户点赞的帖子分页列表。
     *
     * @param userId     用户 ID
     * @param lastLikeId 上一页最后一个点赞记录 ID，首次查询可为空
     * @param pageSize   每页条数
     * @return 帖子分页结果
     */
    @GetMapping("/liked")
    public ResponseEntity<PageResult<PostSummary>> pageUserLikedPosts(
            @RequestParam @NotNull Long userId,
            @RequestParam(required = false) Long lastLikeId,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) Integer pageSize,
            @RequestParam(defaultValue = "NORMAL") String postType) {
        return HttpResponses.noStore(queries.pageUserLikedPosts(userId, lastLikeId, pageSize, postType));
    }

    /**
     * 帖子详情。
     *
     * @param postId 帖子 ID
     * @return 帖子详情
     */
    @GetMapping("/{postId}")
    public ResponseEntity<?> getPost(@PathVariable @NotNull Long postId,
                                     @RequestParam(defaultValue = "detail") String view) {
        if ("edit".equals(view)) {
            if(growthAccess.link(postId)!=null) return editable(growth.editable(postId));
            return editable(editing.get(postId));
        }
        if (!"detail".equals(view)) {
            throw PostProblems.invalid("view", "INVALID_VALUE", "Unsupported view");
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .varyBy("Authorization").body(postConverter.toDetailResponse(queries.getPostDetail(postId)));
    }

    @PatchMapping("/{postId}")
    public ResponseEntity<?> editPost(@PathVariable long postId,
                                      @RequestHeader(value = "If-Match", required = false) String ifMatch,
                                      @RequestBody PostEditRequest request) {
        if(growthAccess.link(postId)!=null) return editable(growth.edit(postId,new cn.jualn.miniapp.module.post.service.growth.GrowthRecordService.Edit(request.getTitle(),request.getContent(),request.getMediaIds(),request.getCategoryId(),request.getTopicIds(),request.getFields()),ifMatch));
        if(request.getFields().contains("mediaIds")) throw PostProblems.invalid("mediaIds","UNKNOWN_FIELD","Ordinary Post does not accept growth media");
        return editable(editing.edit(postId, postConverter.toEditCommand(request), ifMatch));
    }

    /** Native Mini Program compatibility alias; all editing rules remain in the canonical pipeline. */
    @PostMapping("/{postId}:edit")
    public ResponseEntity<?> editPostViaPost(@PathVariable long postId,
                                             @RequestHeader(value = "If-Match", required = false) String ifMatch,
                                             @RequestBody PostEditRequest request) {
        return editPost(postId, ifMatch, request);
    }

    private ResponseEntity<?> editable(VersionedPostValue<?> result) {
        return ResponseEntity.ok().eTag(result.etag()).varyBy("Authorization")
                .cacheControl(CacheControl.noStore()).body(result.value());
    }

    /**
     * 删除帖子。
     *
     * @param postId 帖子 ID
     * @return 操作结果
     */
    @DeleteMapping("/{postId}")
    public ResponseEntity<Void> removePost(@PathVariable @NotNull Long postId) {
        postService.removePost(postId);
        return HttpResponses.noContent();
    }
}
