package cn.jualn.miniapp.module.search.service.index;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.module.activity.model.query.ActivitySearchDocument;
import cn.jualn.miniapp.module.audit.model.AuditStatus;
import cn.jualn.miniapp.module.post.api.PostSearchDocument;
import cn.jualn.miniapp.module.post.model.PostStatus;
import cn.jualn.miniapp.module.search.mapper.SearchDocMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;

import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class SearchIndexTest {
    @Mock
    private SearchDocMapper searchDocMapper;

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
        ActivitySearchDocument activity = ActivitySearchDocument.builder()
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
