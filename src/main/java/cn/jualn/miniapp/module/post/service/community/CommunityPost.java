package cn.jualn.miniapp.module.post.service.community;

import cn.jualn.miniapp.module.post.api.CommunityLifecycle;
import cn.jualn.miniapp.module.post.api.PostAuthorNotice;
import cn.jualn.miniapp.module.post.model.PostDetail;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

public final class CommunityPost {
    private CommunityPost() { }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Submission(Long id, CommunityLifecycle lifecycle, List<String> availableActions,
            PostAuthorNotice notice) {}

    public record Mine(PostDetail post, Submission submission) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Page<T>(List<T> items, boolean hasMore, String nextCursor) {}
}
