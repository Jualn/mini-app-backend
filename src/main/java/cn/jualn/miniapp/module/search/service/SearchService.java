package cn.jualn.miniapp.module.search.service;

import cn.jualn.miniapp.common.constant.RedisKeyConstant;
import cn.jualn.miniapp.common.constant.UserContext;
import cn.jualn.miniapp.module.activity.api.ActivityVisibility;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.result.PageResult;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.post.model.PostSummary;
import cn.jualn.miniapp.module.post.service.query.PostQueries;
import cn.jualn.miniapp.module.search.mapper.SearchDocMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
public class SearchService {

    private static final Set<TargetType> ALLOWED_TARGET_TYPES =
            Set.of(TargetType.POST, TargetType.ACTIVITY);
    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 50;

    private final SearchDocMapper searchDocMapper;
    private final ActivityVisibility activityVisibility;
    private final RedisService redisService;
    private final PostQueries postService;

    public PageResult<PostSummary> searchPosts(PostSearchQuery query) {
        PostSearchQuery actualQuery = query == null ? new PostSearchQuery(null, null, null) : query;
        String keyword = normalizeKeyword(actualQuery.keyword());
        recordHotKeyword(keyword);
        return postService.searchPosts(keyword, actualQuery.lastId(), actualQuery.pageSize());
    }

    public PageResult<SearchResult> pageSearch(SearchPageQuery query) {
        SearchPageQuery actualQuery = query == null ? new SearchPageQuery(null, null, null, null, null) : query;
        String keyword = normalizeKeyword(actualQuery.keyword());
        if (!StringUtils.hasText(keyword)) {
            throw ContractProblemException.badRequest("keyword 不能为空");
        }
        assertTargetType(actualQuery.targetType());
        int pageSize = normalizePageSize(actualQuery.pageSize());
        validateCursor(actualQuery.lastPublishedAt(), actualQuery.lastId());

        List<SearchResult> results = searchDocMapper.selectSearchResults(
                keyword,
                actualQuery.targetType().getCode(),
                actualQuery.lastPublishedAt(),
                actualQuery.lastId(),
                pageSize + 1, currentVisibility()
        );
        boolean hasMore = results.size() > pageSize;
        if (hasMore) {
            results = results.subList(0, pageSize);
        }

        return PageResult.of(results, hasMore,
                results.isEmpty() ? null : results.get(results.size() - 1).getTargetId());
    }

    public List<SearchTabCount> countSearchTabs(String keyword) {
        String normalizedKeyword = normalizeKeyword(keyword);
        if (!StringUtils.hasText(normalizedKeyword)) {
            throw ContractProblemException.badRequest("keyword 不能为空");
        }

        return normalizeTabs(searchDocMapper.selectTabCounts(normalizedKeyword, currentVisibility()));
    }

    private SearchDocMapper.Visibility currentVisibility() {
        var audience = activityVisibility.audience(UserContext.getUserId());
        return new SearchDocMapper.Visibility(audience.person(), audience.organizations());
    }

    private void assertTargetType(TargetType targetType) {
        if (targetType == null || !ALLOWED_TARGET_TYPES.contains(targetType)) {
            throw ContractProblemException.badRequest("仅支持帖子和活动搜索");
        }
    }

    private int normalizePageSize(Integer pageSize) {
        if (pageSize == null || pageSize <= 0) {
            return DEFAULT_PAGE_SIZE;
        }
        return Math.min(pageSize, MAX_PAGE_SIZE);
    }

    private void validateCursor(LocalDateTime lastPublishedAt, Long lastId) {
        if ((lastPublishedAt == null) != (lastId == null)) {
            throw ContractProblemException.badRequest("lastPublishedAt 和 lastId 需同时提供");
        }
    }

    private String normalizeKeyword(String keyword) {
        if (keyword == null) {
            return null;
        }
        return keyword.replaceAll("[+\\-><()~*\"@]", " ").trim();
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

    private List<SearchTabCount> normalizeTabs(List<SearchTabCount> raw) {
        Map<Integer, SearchTabCount> countMap = new LinkedHashMap<>();
        if (raw != null) {
            for (SearchTabCount item : raw) {
                if (item != null && item.getTargetType() != null) {
                    countMap.put(item.getTargetType().getCode(), item);
                }
            }
        }

        List<SearchTabCount> result = new ArrayList<>();
        for (TargetType type : List.of(TargetType.POST, TargetType.ACTIVITY)) {
            SearchTabCount item = countMap.get(type.getCode());
            result.add(SearchTabCount.builder().targetType(type).count(item == null ? 0L : item.getCount()).build());
        }
        return result;
    }
}
