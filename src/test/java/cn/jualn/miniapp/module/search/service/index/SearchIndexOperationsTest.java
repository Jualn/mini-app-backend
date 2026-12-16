package cn.jualn.miniapp.module.search.service.index;

import cn.jualn.miniapp.module.search.service.index.SearchIndexOfflineMapper.Addition;
import cn.jualn.miniapp.module.search.service.index.SearchIndexOfflineMapper.Database;
import cn.jualn.miniapp.module.search.service.index.SearchIndexOfflineMapper.Row;
import cn.jualn.miniapp.module.search.service.index.SearchIndexOfflineMapper.Scope;
import cn.jualn.miniapp.module.search.service.index.SearchIndexOperations.Batch;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import static cn.jualn.miniapp.module.search.service.index.SearchIndexOperations.reconcile;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

class SearchIndexOperationsTest {
    private static final String URL = "jdbc:mysql://127.0.0.1:13372/search_index_test_preview";
    private static final String UUID = "7e365032-9a1d-4d24-8046-7001c68395cd";
    private static final Batch POSTS = new Batch(URL, UUID, 1, 0, 1000, 100);
    private static final Batch ACTIVITIES = new Batch(URL, UUID, 2, 0, 1000, 100);
    private static final LocalDateTime TIME = LocalDateTime.of(2026, 12, 1, 8, 0);
    private final SearchIndexOfflineMapper db = mock(SearchIndexOfflineMapper.class);

    @BeforeEach
    void target() {
        when(db.database()).thenReturn(new Database(UUID, "search_index_test_preview", "8.4.7", "+08:00"));
    }

    private static Row missing(long id, String text) {
        return new Row(id, Scope.PUBLIC, TIME, null, null, text, null, null, null);
    }

    @Test
    void previewReportsGapsWithoutEmittingContentOrWriting() {
        var rows = List.of(
                missing(1, "office notice"),
                new Row(2, Scope.PUBLIC, TIME, null, null, "now", 0, TIME.minusDays(1), "previous"),
                new Row(3, Scope.PUBLIC, null, null, null, "undated", null, null, null),
                new Row(4, Scope.GROWTH, TIME, null, null, null, 1, TIME, "restricted"),
                new Row(5, Scope.ORPHAN, null, null, null, null, 1, TIME, "orphaned"),
                new Row(6, Scope.TEMPORARY, TIME, null, null, null, null, null, null),
                missing(7, "a".repeat(299) + "😃"), missing(8, "  "));
        when(db.inspect(POSTS, false)).thenReturn(rows);
        var report = reconcile(db, POSTS, null);
        assertThat(report.scanned()).isEqualTo(8);
        assertThat(report.missing()).isEqualTo(1);
        assertThat(report.excludedWithDocument()).isEqualTo(2);
        assertThat(report.undated()).isEqualTo(1);
        assertThat(report.ambiguousText()).isEqualTo(2);
        assertThat(report.textDrift()).isEqualTo(1);
        assertThat(report.timeDrift()).isEqualTo(1);
        assertThat(report.statusDrift()).isEqualTo(1);
        assertThat(report.planSha256()).matches("[0-9a-f]{64}");
        assertThat(report.toString()).doesNotContain("office notice", "previous", "restricted", "orphaned", URL, UUID);
        verify(db, never()).insertMissing(anyInt(), any());
    }

    @Test
    void reviewedInsertUsesOnlyUnambiguousMissingRowsAndLegacyText() {
        var rows = List.of(
                new Row(1, Scope.PUBLIC, TIME, "ignored", null, "  " + "中".repeat(315), null, null, null),
                new Row(2, Scope.PUBLIC, TIME, null, null, "new", 0, TIME, "stale"),
                new Row(3, Scope.GROWTH, TIME, null, null, "do not index", null, null, null));
        when(db.inspect(eq(POSTS), anyBoolean())).thenReturn(rows);
        var additions = List.of(new Addition(1, "中".repeat(300), TIME));
        when(db.insertMissing(1, additions)).thenReturn(1);
        String digest = reconcile(db, POSTS, null).planSha256();
        assertThat(reconcile(db, POSTS, digest).inserted()).isEqualTo(1);
        var order = inOrder(db);
        order.verify(db).inspect(POSTS, false);
        order.verify(db).inspect(POSTS, true);
        order.verify(db).insertMissing(1, additions);
        order.verifyNoMoreInteractions();
    }

    @Test
    void activityTextPreservesItsOwnEncodingAndSkipsRestrictedSources() {
        var rows = List.of(new Row(10, Scope.PUBLIC, TIME, " title ", " place ", " summary ", null, null, null),
                new Row(11, Scope.RESTRICTED, TIME, null, null, null, null, null, null));
        when(db.inspect(eq(ACTIVITIES), anyBoolean())).thenReturn(rows);
        var additions = List.of(new Addition(10, "title place summary", TIME));
        when(db.insertMissing(2, additions)).thenReturn(1);
        var report = reconcile(db, ACTIVITIES, null);
        assertThat(report.scopes()).containsEntry(Scope.RESTRICTED, 1);
        assertThat(reconcile(db, ACTIVITIES, report.planSha256()).inserted()).isEqualTo(1);
        verify(db).insertMissing(2, additions);
    }

    @Test
    void changingSourceDocumentPlanOrRangeRejectsTheWholeWrite() {
        when(db.inspect(POSTS, false)).thenReturn(List.of(missing(1, "one"), missing(2, "two")));
        String digest = reconcile(db, POSTS, null).planSha256();
        for (var second : List.of(missing(2, "changed"), missing(3, "two"),
                new Row(2, Scope.GROWTH, TIME, null, null, null, null, null, null),
                new Row(2, Scope.PUBLIC, TIME, null, null, "two", 1, TIME, "new writer"),
                new Row(2, Scope.PUBLIC, TIME.plusSeconds(1), null, null, "two", null, null, null))) {
            when(db.inspect(POSTS, true)).thenReturn(List.of(missing(1, "one"), second));
            assertThrows(IllegalStateException.class, () -> reconcile(db, POSTS, digest));
        }
        var differentRange = new Batch(URL, UUID, 1, 0, 999, 100);
        when(db.inspect(differentRange, true)).thenReturn(List.of(missing(1, "one"), missing(2, "two")));
        assertThrows(IllegalStateException.class, () -> reconcile(db, differentRange, digest));
        verify(db, never()).insertMissing(anyInt(), any());
    }

    @Test
    void partialInsertAndDuplicateConflictAreNeverAcceptedAsSuccess() {
        when(db.inspect(eq(POSTS), anyBoolean())).thenReturn(List.of(missing(1, "one"), missing(2, "two")));
        String digest = reconcile(db, POSTS, null).planSha256();
        when(db.insertMissing(anyInt(), any())).thenReturn(1).thenThrow(new org.springframework.dao.DuplicateKeyException("race"));
        assertThrows(IllegalStateException.class, () -> reconcile(db, POSTS, digest));
        assertThrows(org.springframework.dao.DuplicateKeyException.class, () -> reconcile(db, POSTS, digest));
        verify(db, times(2)).insertMissing(anyInt(), any());
    }

    @Test
    void serverIdentityAndWindowAreMandatory() {
        for (String url : List.of(URL + "?option=true", URL.replace("127.0.0.1", "remote"),
                URL.replace("13372", "65536"))) {
            assertThrows(IllegalArgumentException.class, () -> new Batch(url, UUID, 1, 0, 10, 5));
        }
        assertThrows(IllegalArgumentException.class, () -> new Batch(URL, UUID, 3, 0, 10, 5));
        assertThrows(IllegalArgumentException.class, () -> new Batch(URL, UUID, 1, 10, 10, 5));
        assertThrows(IllegalArgumentException.class, () -> new Batch(URL, UUID, 1, 0, 10, 101));
        when(db.database()).thenReturn(new Database(UUID, "other", "8.4.1", "+08:00"),
                new Database("wrong", "search_index_test_preview", "8.4.7", "+08:00"),
                new Database(UUID, "search_index_test_preview", "8.0.1", "+08:00"),
                new Database(UUID, "search_index_test_preview", "8.4.7", "+00:00"));
        for (int i = 0; i < 4; i++) assertThrows(IllegalStateException.class, () -> reconcile(db, POSTS, null));
        verify(db, never()).inspect(any(), anyBoolean());
    }

    @Test
    void keysetContinuationAndEmptyPlansCannotBecomeUnboundedWrites() {
        var batch = new Batch(URL, UUID, 2, 100, 600, 1);
        when(db.inspect(batch, false)).thenReturn(List.of(missing(300, "summary")));
        assertThat(reconcile(db, batch, null).resumeAfter()).isEqualTo(300L);
        when(db.inspect(batch, false)).thenReturn(List.of(missing(100, "old")));
        assertThrows(IllegalStateException.class, () -> reconcile(db, batch, null));
        when(db.inspect(batch, false)).thenReturn(List.of(missing(301, "one"), missing(302, "two")));
        assertThrows(IllegalStateException.class, () -> reconcile(db, batch, null));
        when(db.inspect(batch, false)).thenReturn(List.of());
        assertThat(reconcile(db, batch, null).planSha256()).isNull();
        assertThrows(IllegalStateException.class, () -> reconcile(db, batch, "0".repeat(64)));
        verify(db, never()).insertMissing(anyInt(), any());
    }

    @Test
    void offlineSqlIsIsolatedAndLimitsEachInputBeforeMerging() throws Exception {
        String resource = "offline/search/SearchIndexOfflineMapper.xml";
        var global = new PathMatchingResourcePatternResolver().getResources("classpath*:/mapper/*.xml");
        assertThat(global).noneMatch(file -> "SearchIndexOfflineMapper.xml".equals(file.getFilename()));
        var config = new Configuration();
        try (var xml = Objects.requireNonNull(getClass().getClassLoader().getResourceAsStream(resource))) {
            new XMLMapperBuilder(xml, config, resource, config.getSqlFragments()).parse();
        }
        String namespace = SearchIndexOfflineMapper.class.getName() + ".";
        var inspect = config.getMappedStatement(namespace + "inspect");
        for (var batch : List.of(POSTS, ACTIVITIES)) {
            var dry = inspect.getBoundSql(Map.of("batch", batch, "lock", false)).getSql().replaceAll("\\s+", " ").trim();
            assertThat(dry).contains("id > ? AND id <= ?", "target_id > ? AND target_id <= ?",
                    "ORDER BY id LIMIT ?", "ORDER BY target_id LIMIT ?", "UNION DISTINCT",
                    "candidates ORDER BY id LIMIT ?", "LEFT JOIN search_doc sd ON sd.target_type=? AND sd.target_id=k.id")
                    .doesNotContain("FOR SHARE", "INSERT", "DELETE", "UPDATE");
            if (batch == POSTS) assertThat(dry).contains("g.post_id IS NULL", "p.audit_status=1", "p.admin_hidden=FALSE");
            else assertThat(dry).contains("a.publish_status=1", "am.activity_id IS NULL OR am.visibility='PUBLIC'");
            var locked = inspect.getBoundSql(Map.of("batch", batch, "lock", true)).getSql().replaceAll("\\s+", " ").trim();
            assertThat(locked).isEqualTo(dry + " FOR SHARE");
        }
        String insert = config.getMappedStatement(namespace + "insertMissing").getBoundSql(Map.of(
                "type", 1, "rows", List.of(new Addition(1, "sentinel", TIME)))).getSql();
        assertThat(insert).contains("INSERT INTO search_doc").doesNotContain("REPLACE", "IGNORE", "DUPLICATE", "UPDATE", "sentinel");
    }
}
