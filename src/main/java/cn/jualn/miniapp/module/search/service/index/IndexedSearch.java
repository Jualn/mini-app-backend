package cn.jualn.miniapp.module.search.service.index;

import cn.jualn.miniapp.common.constant.UserContext;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.result.PageResult;
import cn.jualn.miniapp.module.activity.api.ActivityVisibility;
import cn.jualn.miniapp.module.search.mapper.SearchDocMapper;
import cn.jualn.miniapp.module.search.model.SearchKeyword;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.List;

/** The unified search endpoints read the index, but check current subject visibility in both queries. */
@Service
@RequiredArgsConstructor
public class IndexedSearch {
    private static final List<TargetType> TABS = List.of(TargetType.POST, TargetType.ACTIVITY);
    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 50;

    private final SearchDocMapper searchDocMapper;
    private final ActivityVisibility activityVisibility;

    public PageResult<SearchHit> pageSearch(SearchPageQuery query) {
        SearchPageQuery actualQuery = query == null ? new SearchPageQuery(null, null, null, null, null) : query;
        String keyword = new SearchKeyword(actualQuery.keyword()).requireText();
        assertTargetType(actualQuery.targetType());
        int pageSize = normalizePageSize(actualQuery.pageSize());
        validateCursor(actualQuery.lastPublishedAt(), actualQuery.lastId());

        var rows = searchDocMapper.selectSearchResults(keyword, actualQuery.targetType().getCode(),
                actualQuery.lastPublishedAt(), actualQuery.lastId(), pageSize + 1, currentVisibility());
        var hits = rows.stream().limit(pageSize)
                .map(row -> new SearchHit(row.targetType(), row.targetId(), row.title(), row.summary(),
                        row.likeCount(), row.commentCount(), row.viewCount(), row.publishedAt()))
                .toList();
        return PageResult.of(hits, rows.size() > pageSize, hits.isEmpty() ? null : hits.get(hits.size() - 1).targetId());
    }

    public List<SearchTabCount> countSearchTabs(String keyword) {
        String text = new SearchKeyword(keyword).requireText();
        var rows = searchDocMapper.selectTabCounts(text, currentVisibility());
        var counts = new EnumMap<TargetType, SearchDocMapper.CountRow>(TargetType.class);
        if (rows != null) {
            for (var row : rows) {
                if (row != null && row.targetType() != null) counts.put(row.targetType(), row);
            }
        }
        return TABS.stream().map(type -> {
            var item = counts.get(type);
            return new SearchTabCount(type, item == null ? 0L : item.count());
        }).toList();
    }

    private SearchDocMapper.Visibility currentVisibility() {
        var audience = activityVisibility.audience(UserContext.getUserId());
        return new SearchDocMapper.Visibility(audience.person(), audience.organizations());
    }

    private void assertTargetType(TargetType targetType) {
        if (targetType == null || !TABS.contains(targetType)) {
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
}
