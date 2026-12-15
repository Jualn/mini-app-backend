package cn.jualn.miniapp.module.post.web;

import cn.jualn.miniapp.module.post.service.community.CommunityPost.Mine;
import cn.jualn.miniapp.module.post.service.community.CommunityPost.Page;
import cn.jualn.miniapp.module.post.service.community.CommunityPost.Submission;
import cn.jualn.miniapp.module.post.service.community.PostCommunityService;
import cn.jualn.miniapp.module.post.service.personal.SavedPosts.FavoriteState;
import cn.jualn.miniapp.module.post.service.personal.SavedPosts.Saved;
import cn.jualn.miniapp.module.post.service.personal.SavedPosts;
import java.time.OffsetDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController @RequiredArgsConstructor
public class PersonalPostController {
    private final PostCommunityService community;
    private final SavedPosts savedPosts;
    @GetMapping("/v1/users/me/posts")
    public ResponseEntity<Page<Mine>> mine(@RequestParam(required=false) String cursor,@RequestParam(defaultValue="20") int pageSize,@RequestParam(defaultValue="NORMAL") String postType) {return noStore(community.mine(cursor,pageSize,postType));}
    @GetMapping("/v1/users/me/posts/{postId}")
    public ResponseEntity<Mine> mine(@PathVariable long postId) {return noStore(community.mine(postId));}
    @GetMapping("/v1/users/me/posts/creation-receipt")
    public ResponseEntity<Submission> receipt(@RequestParam String key) {return noStore(community.receipt(key));}
    @GetMapping("/v1/post/{postId}/favorite")
    public ResponseEntity<FavoriteState> favorite(@PathVariable long postId) {return noStore(savedPosts.favorite(postId,null));}
    @PutMapping("/v1/post/{postId}/favorite")
    public ResponseEntity<FavoriteState> set(@PathVariable long postId) {return noStore(savedPosts.favorite(postId,true));}
    @DeleteMapping("/v1/post/{postId}/favorite")
    public ResponseEntity<FavoriteState> remove(@PathVariable long postId) {return noStore(savedPosts.favorite(postId,false));}
    @GetMapping("/v1/users/me/post-favorites")
    public ResponseEntity<Page<Saved>> favorites(@RequestParam(required=false) String cursor,@RequestParam(defaultValue="20") int pageSize,@RequestParam(defaultValue="NORMAL") String postType) {return noStore(savedPosts.saved(false,cursor,pageSize,postType));}
    @GetMapping("/v1/users/me/post-view-history")
    public ResponseEntity<Page<Saved>> history(@RequestParam(required=false) String cursor,@RequestParam(defaultValue="20") int pageSize,@RequestParam(defaultValue="NORMAL") String postType) {return noStore(savedPosts.saved(true,cursor,pageSize,postType));}
    public record HistoryClearedResponse(OffsetDateTime clearedThrough) { }

    @DeleteMapping("/v1/users/me/post-view-history")
    public ResponseEntity<HistoryClearedResponse> clear() {return noStore(new HistoryClearedResponse(savedPosts.clearHistory()));}
    private <T> ResponseEntity<T> noStore(T value) {return ResponseEntity.ok().cacheControl(CacheControl.noStore()).varyBy("Authorization").body(value);}
}
