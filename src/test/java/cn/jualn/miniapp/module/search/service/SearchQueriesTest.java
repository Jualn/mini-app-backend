package cn.jualn.miniapp.module.search.service;

import cn.jualn.miniapp.common.constant.RedisKeyConstant;
import cn.jualn.miniapp.common.constant.UserContext;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.result.PageResult;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.activity.api.ActivityVisibility;
import cn.jualn.miniapp.module.activity.api.ParticipationAudience;
import cn.jualn.miniapp.module.post.model.PostSummary;
import cn.jualn.miniapp.module.post.service.query.PostQueries;
import cn.jualn.miniapp.module.search.mapper.SearchDocMapper;
import cn.jualn.miniapp.module.search.service.index.IndexedSearch;
import cn.jualn.miniapp.module.search.service.index.SearchPageQuery;
import cn.jualn.miniapp.module.search.service.post.PostSearch;
import cn.jualn.miniapp.module.search.service.post.PostSearchQuery;
import cn.jualn.miniapp.module.search.web.SearchController;
import cn.jualn.miniapp.module.search.web.SearchConverter;
import cn.jualn.miniapp.module.search.web.SearchPageRequest;
import cn.jualn.miniapp.module.search.web.SearchResultResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SearchQueriesTest {
    @AfterEach
    void clearContext() {
        UserContext.clear();
    }

    @Mock
    private SearchDocMapper searchDocMapper;
    @Mock
    private ActivityVisibility activityVisibility;
    @Mock
    private RedisService redisService;
    @Mock
    private PostQueries postService;

    @Test
    void searchPosts_shouldDelegateAndRecordHotKeyword() {
        UserContext.setUserId(7L);
        when(redisService.setIfAbsent(RedisKeyConstant.searchHotDedup(7L, "java"),
                "1", RedisKeyConstant.SEARCH_HOT_DEDUP_TTL)).thenReturn(true);
        var service = new PostSearch(redisService, postService);
        PageResult<PostSummary> pageResult = PageResult.of(List.of(
                PostSummary.builder().id(10L).build()
        ), false);
        pageResult.setNextCursor(10L);
        when(postService.searchPosts("java", 99L, 1)).thenReturn(pageResult);

        PostSearchQuery query = new PostSearchQuery("  java  ", 99L, 1);

        var result = service.searchPosts(query);

        assertEquals(10L, result.getNextCursor());
        verify(redisService).zIncrementScore(RedisKeyConstant.SEARCH_HOT_ZSET, "java", 1D);
        verify(postService).searchPosts("java", 99L, 1);
    }

    @Test
    void pageSearch_shouldReturnHasMoreAndNextCursor() {
        var service = new IndexedSearch(searchDocMapper, activityVisibility);
        when(activityVisibility.audience(null)).thenReturn(new ParticipationAudience(null, List.of()));
        when(searchDocMapper.selectSearchResults(
                any(), any(), any(), any(), any(), any()
        )).thenReturn(List.of(
                new SearchDocMapper.HitRow(TargetType.POST, 20L, null, null, null, null, null, null),
                new SearchDocMapper.HitRow(TargetType.POST, 10L, null, null, null, null, null, null)
        ));

        SearchPageQuery query = new SearchPageQuery("  java  ", TargetType.POST, 99L, LocalDateTime.now(), 1);

        var result = service.pageSearch(query);

        assertEquals(20L, result.getNextCursor());
        assertEquals(Boolean.TRUE, result.getHasMore());
        verify(searchDocMapper).selectSearchResults("java", TargetType.POST.getCode(), query.lastPublishedAt(), 99L, 2,
                new SearchDocMapper.Visibility(null, List.of()));
    }

    private SearchController controller() {
        return new SearchController(new PostSearch(redisService, postService),
                new IndexedSearch(searchDocMapper, activityVisibility), Mappers.getMapper(SearchConverter.class));
    }

    @Test
    void indexedResponses_shouldKeepActivityFieldsAndCursorEvenForTheLastPage() {
        var time = LocalDateTime.of(2026, 5, 31, 10, 0);
        var visibility = new SearchDocMapper.Visibility(null, List.of());
        when(activityVisibility.audience(null)).thenReturn(new ParticipationAudience(null, List.of()));
        when(searchDocMapper.selectSearchResults("java", TargetType.ACTIVITY.getCode(), null, null, 21, visibility))
                .thenReturn(List.of(new SearchDocMapper.HitRow(TargetType.ACTIVITY, 11L, "title", "text", 2, 3, 4, time)));
        var request = new SearchPageRequest();
        request.setKeyword(" +java* ");
        request.setTargetType(TargetType.ACTIVITY);

        var result = controller().pageSearch(request);

        assertEquals(List.of(new SearchResultResponse(TargetType.ACTIVITY, 11L, "title", "text", 2, 3, 4, time)),
                result.getList());
        assertEquals(Boolean.FALSE, result.getHasMore());
        assertEquals(11L, result.getNextCursor());
        verifyNoInteractions(redisService, postService);
    }

    @Test
    void countSearchTabs_shouldReadCurrentVisibilityAndFillMissingTabs() {
        UserContext.setUserId(7L);
        var visibility = new SearchDocMapper.Visibility("person", List.of("organization"));
        when(activityVisibility.audience(7L)).thenReturn(new ParticipationAudience("person", List.of("organization")));
        when(searchDocMapper.selectTabCounts("java", visibility)).thenReturn(List.of(
                new SearchDocMapper.CountRow(TargetType.POST, 12L)
        ));

        var request = new SearchPageRequest();
        request.setKeyword(" java ");
        var result = controller().countSearchTabs(request);

        assertEquals(2, result.size());
        assertEquals(TargetType.POST, result.get(0).targetType());
        assertEquals(TargetType.ACTIVITY, result.get(1).targetType());
        assertEquals(12L, result.get(0).count());
        assertEquals(0L, result.get(1).count());
        verify(searchDocMapper).selectTabCounts("java", visibility);
        verifyNoInteractions(redisService, postService);
    }
}
