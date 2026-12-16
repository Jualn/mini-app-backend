package cn.jualn.miniapp.module.search.service.post;

import cn.jualn.miniapp.common.constant.RedisKeyConstant;
import cn.jualn.miniapp.common.constant.UserContext;
import cn.jualn.miniapp.common.result.PageResult;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.post.model.PostSummary;
import cn.jualn.miniapp.module.post.service.query.PostQueries;
import cn.jualn.miniapp.module.search.model.SearchKeyword;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/** Post-owned feed, including its legacy cursor. Only this path records hot keywords. */
@Service
@RequiredArgsConstructor
public class PostSearch {
    private final RedisService redisService;
    private final PostQueries posts;

    public PageResult<PostSummary> searchPosts(PostSearchQuery query) {
        PostSearchQuery actualQuery = query == null ? new PostSearchQuery(null, null, null) : query;
        String keyword = new SearchKeyword(actualQuery.keyword()).value();
        recordHotKeyword(keyword);
        return posts.searchPosts(keyword, actualQuery.lastId(), actualQuery.pageSize());
    }

    private void recordHotKeyword(String keyword) {
        if (!StringUtils.hasText(keyword)) {
            return;
        }

        if (UserContext.getUserId() == null) {
            return; // 无法区分用户，无法去重，放弃记录
        }

        String dedupKey = RedisKeyConstant.searchHotDedup(UserContext.getUserId(), keyword);
        boolean isNew = redisService.setIfAbsent(dedupKey, "1", RedisKeyConstant.SEARCH_HOT_DEDUP_TTL);
        if (isNew) {
            redisService.zIncrementScore(RedisKeyConstant.SEARCH_HOT_ZSET, keyword, 1D);
            redisService.zRemoveRange(RedisKeyConstant.SEARCH_HOT_ZSET, 0, -101);
        }
    }
}
