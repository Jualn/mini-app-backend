package cn.jualn.miniapp.module.comment.web;

import cn.jualn.miniapp.module.comment.service.community.CommentSubmission;
import cn.jualn.miniapp.module.comment.service.community.CommentThread;
import cn.jualn.miniapp.module.comment.service.community.CommentThreads;
import cn.jualn.miniapp.module.comment.service.community.CommunityCommentService;
import cn.jualn.miniapp.module.comment.service.community.PersonalComment;
import cn.jualn.miniapp.module.comment.service.community.PersonalCommentPage;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class PersonalCommentController {
    private final CommentThreads threads;
    private final CommunityCommentService comments;

    @GetMapping("/v1/users/me/post-comments")
    public ResponseEntity<PersonalCommentPage> mine(@RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "20") int pageSize, @RequestParam(defaultValue = "NORMAL") String postType) {
        return response(comments.mine(cursor, pageSize, postType));
    }

    @GetMapping("/v1/users/me/post-comments/{commentId}")
    public ResponseEntity<PersonalComment> mine(@PathVariable long commentId) {
        return response(comments.mine(commentId));
    }

    @GetMapping("/v1/users/me/post-comments/creation-receipt")
    public ResponseEntity<CommentSubmission> receipt(@RequestParam String key) {
        return response(comments.receipt(key));
    }

    @GetMapping("/v1/comment/{commentId}/context")
    public ResponseEntity<CommentThread.Context> context(@PathVariable long commentId, @RequestParam long postId) {
        return response(threads.context(postId, commentId));
    }

    private <T> ResponseEntity<T> response(T value) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).varyBy("Authorization").body(value);
    }
}
