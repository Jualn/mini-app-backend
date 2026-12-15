package cn.jualn.miniapp.module.search.service;

import cn.jualn.miniapp.common.constant.RedisKeyConstant;
import cn.jualn.miniapp.common.constant.UserContext;
import cn.jualn.miniapp.module.activity.api.ActivityVisibility;
import cn.jualn.miniapp.module.activity.api.ParticipationAudience;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.result.PageResult;
import cn.jualn.miniapp.infrastructure.cache.RedisService;
import cn.jualn.miniapp.module.audit.model.AuditStatus;
import cn.jualn.miniapp.module.post.model.PostSummary;
import cn.jualn.miniapp.module.post.api.PostSearchDocument;
import cn.jualn.miniapp.module.post.model.PostStatus;
import cn.jualn.miniapp.module.post.service.query.PostQueries;
import cn.jualn.miniapp.module.search.mapper.SearchDocMapper;
import cn.jualn.miniapp.module.activity.model.query.ActivitySearchBO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SearchServiceTest {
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
        SearchService service = new SearchService(searchDocMapper, activityVisibility, redisService, postService);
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
        SearchService service = new SearchService(searchDocMapper, activityVisibility, redisService, postService);
        when(activityVisibility.audience(null)).thenReturn(new ParticipationAudience(null, List.of()));
        when(searchDocMapper.selectSearchResults(
                any(), any(), any(), any(), any(), any()
        )).thenReturn(List.of(
                SearchResult.builder().targetType(TargetType.POST).targetId(20L).build(),
                SearchResult.builder().targetType(TargetType.POST).targetId(10L).build()
        ));

        SearchPageQuery query = new SearchPageQuery("  java  ", TargetType.POST, 99L, LocalDateTime.now(), 1);

        var result = service.pageSearch(query);

        assertEquals(20L, result.getNextCursor());
        assertEquals(Boolean.TRUE, result.getHasMore());
        verify(searchDocMapper).selectSearchResults("java", TargetType.POST.getCode(), query.lastPublishedAt(), 99L, 2,
                new SearchDocMapper.Visibility(null, List.of()));
    }

    @Test
    void countSearchTabs_shouldReadCurrentVisibilityAndFillMissingTabs() {
        SearchService service = new SearchService(searchDocMapper, activityVisibility, redisService, postService);
        UserContext.setUserId(7L);
        var visibility = new SearchDocMapper.Visibility("person", List.of("organization"));
        when(activityVisibility.audience(7L)).thenReturn(new ParticipationAudience("person", List.of("organization")));
        when(searchDocMapper.selectTabCounts("java", visibility)).thenReturn(List.of(
                SearchTabCount.builder().targetType(TargetType.POST).count(12L).build()
        ));

        List<SearchTabCount> result = service.countSearchTabs(" java ");

        assertEquals(2, result.size());
        assertEquals(12L, result.get(0).getCount());
        assertEquals(0L, result.get(1).getCount());
        verify(searchDocMapper).selectTabCounts("java", visibility);
        org.mockito.Mockito.verifyNoInteractions(redisService);
    }

    @Test
    void syncPost_shouldUpsertOnlyWhenPostIsPublishedAndPassed() {
        SearchIndex service = new SearchIndex(searchDocMapper);
        PostSearchDocument post = PostSearchDocument.builder()
                .id(5L)
                .status(PostStatus.PUBLISHED)
                .auditStatus(AuditStatus.PASS)
                .content("hello world")
                .publishedAt(LocalDateTime.of(2026, 5, 31, 10, 0))
                .build();

        service.syncPost(post);

        verify(searchDocMapper).upsert(TargetType.POST.getCode(), 5L, "hello world", 1, post.getPublishedAt());
    }

    @Test
    void syncActivity_shouldHideUnpublishedActivity() {
        SearchIndex service = new SearchIndex(searchDocMapper);
        ActivitySearchBO activity = ActivitySearchBO.builder()
                .id(9L)
                .publishStatus(0)
                .title("activity")
                .summary("content")
                .publishedAt(LocalDateTime.of(2026, 5, 31, 10, 0))
                .build();

        service.syncActivity(activity);

        verify(searchDocMapper).upsert(TargetType.ACTIVITY.getCode(), 9L, "activity content", 0, activity.getPublishedAt());
    }
}
