package cn.jualn.miniapp.module.search.service.index;

import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Param;

/** Outside the application's MapperScan. Only the explicit offline command opens this writer. */
interface SearchIndexOfflineMapper {
    record Database(String uuid, String schemaName, String version, String sessionZone) {}

    enum Scope { PUBLIC, GROWTH, RESTRICTED, TEMPORARY, UNPUBLISHED, NOT_NORMAL, ORPHAN }

    record Row(long targetId, Scope scope, LocalDateTime publishedAt, String title, String location,
               String body, Integer storedStatus, LocalDateTime storedPublishedAt, String storedTextHash) {}

    record Addition(long targetId, String text, LocalDateTime publishedAt) {}

    Database database();

    List<Row> inspect(@Param("batch") SearchIndexOperations.Batch batch, @Param("lock") boolean lock);

    int insertMissing(@Param("type") int type, @Param("rows") List<Addition> rows);
}
