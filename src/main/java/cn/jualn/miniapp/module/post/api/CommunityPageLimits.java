package cn.jualn.miniapp.module.post.api;

import cn.jualn.miniapp.module.post.PostProblems;
import cn.jualn.miniapp.module.post.model.PostType;

/** Shared query policy for personal community collections and post discussion threads. */
public final class CommunityPageLimits {
    private CommunityPageLimits() {}

    public static void personal(String postType, int pageSize) {
        if (!"ALL".equals(postType) && !PostType.isCommunityCode(postType)) {
            throw PostProblems.invalid("postType", "INVALID_VALUE", "Unsupported type");
        }
        size(pageSize);
    }

    public static void size(int pageSize) {
        if (pageSize < 1 || pageSize > 50) {
            throw PostProblems.invalid("pageSize", "INVALID_VALUE", "Use pageSize 1..50");
        }
    }
}
