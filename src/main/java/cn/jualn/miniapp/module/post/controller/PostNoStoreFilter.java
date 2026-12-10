package cn.jualn.miniapp.module.post.controller;

import cn.jualn.miniapp.common.web.NoStoreFilter;
import org.springframework.stereotype.Component;

@Component
public class PostNoStoreFilter extends NoStoreFilter {
    public PostNoStoreFilter() {
        super(path -> path.matches("/v1/(post|comment|post-categories|topics|users/me/posts|users/me/post-comments|users/me/post-favorites|users/me/post-view-history|reports|admin/contents|admin/post-categories|admin/topics)(/.*)?"), true);
    }
}
