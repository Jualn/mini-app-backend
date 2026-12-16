package cn.jualn.miniapp.module.search.web;

import cn.jualn.miniapp.common.result.PageResult;
import cn.jualn.miniapp.common.web.LegacySuccess;
import cn.jualn.miniapp.module.post.model.PostSummary;
import cn.jualn.miniapp.module.search.service.index.IndexedSearch;
import cn.jualn.miniapp.module.search.service.index.SearchHit;
import cn.jualn.miniapp.module.search.service.index.SearchPageQuery;
import cn.jualn.miniapp.module.search.service.index.SearchTabCount;
import cn.jualn.miniapp.module.search.service.post.PostSearch;
import cn.jualn.miniapp.module.search.service.post.PostSearchQuery;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Validated
@RestController
@RequestMapping("/v1/search")
@RequiredArgsConstructor
public class SearchController {

    private final PostSearch posts;
    private final IndexedSearch indexed;
    private final SearchConverter searchConverter;

    @GetMapping("/posts")
    public LegacySuccess<PageResult<PostSummary>> searchPosts(@Valid PostSearchRequest query) {
        var criteria = new PostSearchQuery(query.getKeyword(), query.getLastId(), query.getPageSize());
        return LegacySuccess.of(posts.searchPosts(criteria));
    }

    @GetMapping
    public PageResult<SearchResultResponse> pageSearch(@Valid SearchPageRequest query) {
        SearchPageQuery criteria = searchConverter.toQuery(query);
        PageResult<SearchHit> pageResult = indexed.pageSearch(criteria);
        return PageResult.of(
                searchConverter.toResponses(pageResult.getList()),
                pageResult.getHasMore(),
                pageResult.getNextCursor()
        );
    }

    @GetMapping("/count")
    public List<SearchTabCountResponse> countSearchTabs(@Valid SearchPageRequest query) {
        List<SearchTabCount> counts = indexed.countSearchTabs(query.getKeyword());
        return searchConverter.toTabResponses(counts);
    }
}
