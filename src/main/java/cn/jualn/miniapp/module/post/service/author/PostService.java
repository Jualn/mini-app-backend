package cn.jualn.miniapp.module.post.service.author;

import cn.jualn.miniapp.module.post.model.PostSummary;

/**
 * Author-facing publication and deletion. Query and governance capabilities are separate.
 */
public interface PostService {
    PostSummary createPost(CreatePostCommand command);

    void removePost(Long postId);
}
