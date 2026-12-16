package cn.jualn.miniapp.module.search.service.index;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.module.search.service.index.SearchIndexOfflineMapper.Addition;
import cn.jualn.miniapp.module.search.service.index.SearchIndexOfflineMapper.Scope;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import javax.sql.DataSource;
import org.apache.ibatis.logging.nologging.NoLoggingImpl;
import org.apache.ibatis.session.Configuration;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** Offline only. One bounded, explicitly targeted batch per invocation. Never boot the application. */
public final class SearchIndexOperations {
    private SearchIndexOperations() {}

    record Batch(String url, String serverUuid, int type, long afterId, long throughId, int limit) {
        Batch {
            if (!url.matches("jdbc:mysql://127[.]0[.]0[.]1:[1-9][0-9]{0,4}/[a-zA-Z0-9_]{1,64}")
                    || Integer.parseInt(url.substring(url.lastIndexOf(':') + 1, url.lastIndexOf('/'))) > 65535
                    || !UUID.fromString(serverUuid).toString().equals(serverUuid)
                    || (type != TargetType.POST.getCode() && type != TargetType.ACTIVITY.getCode())
                    || afterId < 0 || throughId <= afterId || limit < 1 || limit > 100) {
                throw new IllegalArgumentException("Expected explicit loopback database, UUID, POST/ACTIVITY, ID range and limit 1..100");
            }
        }
    }

    /** No source content, document hashes, personal identities or per-target findings in command output. */
    record Report(int scanned, Long resumeAfter, Map<Scope, Integer> scopes, int excludedWithDocument,
                  int undated, int ambiguousText, int missing, int statusDrift, int timeDrift, int textDrift,
                  int inserted, String planSha256) {}

    public static void main(String[] args) {
        if (args.length != 6 && !(args.length == 8 && "--insert-missing".equals(args[6])
                && args[7].matches("[0-9a-f]{64}"))) {
            throw new IllegalArgumentException("Usage: <loopback-jdbc-url> <uuid> POST|ACTIVITY <afterId> <throughId> <limit> [--insert-missing <reviewed-sha256>]");
        }
        try {
            var batch = new Batch(args[0], args[1], TargetType.valueOf(args[2]).getCode(),
                    Long.parseLong(args[3]), Long.parseLong(args[4]), Integer.parseInt(args[5]));
            var source = new DriverManagerDataSource(batch.url()
                    + "?connectionTimeZone=%2B08:00&forceConnectionTimeZoneToSession=true&connectTimeout=5000&socketTimeout=30000",
                    credential("SEARCH_INDEX_DB_USER"), credential("SEARCH_INDEX_DB_PASSWORD"));
            System.out.println(run(source, batch, args.length == 8 ? args[7] : null));
        } catch (Exception failure) {
            // Do not print SQL, bound text, connection details or driver exception chains.
            throw new IllegalStateException("Search reconciliation did not complete (" + failure.getClass().getSimpleName()
                    + "). Verify the target and preview again before any further write.");
        }
    }

    private static String credential(String key) {
        String value = System.getenv(key);
        if (value == null || value.isBlank()) throw new IllegalArgumentException("Missing database credentials");
        return value;
    }

    static Report run(DataSource source, Batch batch, String reviewedPlan) throws Exception {
        var config = new Configuration();
        config.setLogImpl(NoLoggingImpl.class);
        config.setCacheEnabled(false);
        var factory = new SqlSessionFactoryBean();
        factory.setConfiguration(config);
        factory.setDataSource(source);
        factory.setMapperLocations(new ClassPathResource("offline/search/SearchIndexOfflineMapper.xml"));
        var session = new SqlSessionTemplate(Objects.requireNonNull(factory.getObject()));
        var tx = new TransactionTemplate(new DataSourceTransactionManager(source));
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        tx.setReadOnly(reviewedPlan == null);
        tx.setTimeout(30);
        return tx.execute(status -> reconcile(session.getMapper(SearchIndexOfflineMapper.class), batch, reviewedPlan));
    }

    static Report reconcile(SearchIndexOfflineMapper db, Batch batch, String reviewedPlan) {
        var target = db.database();
        if (!batch.serverUuid().equals(target.uuid()) || !target.version().startsWith("8.4.")
                || !batch.url().substring(batch.url().lastIndexOf('/') + 1).equals(target.schemaName())
                || !"+08:00".equals(target.sessionZone())) {
            throw new IllegalStateException("Unexpected MySQL instance, version, schema or business time zone");
        }
        var rows = db.inspect(batch, reviewedPlan != null);
        if (rows.size() > batch.limit()) throw new IllegalStateException("Batch limit exceeded");
        var scopes = new EnumMap<Scope, Integer>(Scope.class);
        var missing = new ArrayList<Addition>();
        var plan = new StringBuilder("search-doc-insert-v1|").append(batch.url()).append('|').append(batch.serverUuid())
                .append('|').append(batch.type()).append('|').append(batch.afterId()).append('|')
                .append(batch.throughId()).append('|').append(batch.limit());
        long last = batch.afterId();
        int excludedWithDocument = 0, undated = 0, ambiguousText = 0, statusDrift = 0, timeDrift = 0, textDrift = 0;
        for (var row : rows) {
            if (row.targetId() <= last || row.targetId() > batch.throughId()) {
                throw new IllegalStateException("Unexpected target order or range");
            }
            last = row.targetId();
            scopes.merge(row.scope(), 1, Integer::sum);
            plan.append('\n').append(last).append('|').append(row.scope()).append('|').append(row.storedStatus());
            if (row.scope() != Scope.PUBLIC) {
                if (row.storedStatus() != null) excludedWithDocument++;
                continue;
            }
            if (row.publishedAt() == null) {
                undated++;
                continue;
            }
            String text = batch.type() == TargetType.POST.getCode() ? SearchIndex.postText(row.body())
                    : SearchIndex.activityText(row.title(), row.location(), row.body());
            // A legacy 300-UTF-16-unit cut can split a supplementary character. Do not invent an encoding.
            if (text.isBlank() || !StandardCharsets.UTF_8.newEncoder().canEncode(text)) {
                ambiguousText++;
                continue;
            }
            String textHash = sha256(text);
            plan.append('|').append(row.publishedAt()).append('|').append(textHash)
                    .append('|').append(row.storedPublishedAt()).append('|').append(row.storedTextHash());
            if (row.storedStatus() == null) {
                missing.add(new Addition(last, text, row.publishedAt()));
            } else {
                if (row.storedStatus() != 1) statusDrift++;
                if (!row.publishedAt().equals(row.storedPublishedAt())) timeDrift++;
                if (!textHash.equals(row.storedTextHash())) textDrift++;
            }
        }
        String fingerprint = missing.isEmpty() ? null : sha256(plan.toString());
        int inserted = 0;
        if (reviewedPlan != null) {
            if (!reviewedPlan.equals(fingerprint)) throw new IllegalStateException("No matching reviewed batch");
            inserted = db.insertMissing(batch.type(), missing);
            if (inserted != missing.size()) throw new IllegalStateException("Unexpected insert count");
        }
        Long resumeAfter = rows.size() == batch.limit() && last < batch.throughId() ? last : null;
        return new Report(rows.size(), resumeAfter, Map.copyOf(scopes), excludedWithDocument, undated, ambiguousText,
                missing.size(), statusDrift, timeDrift, textDrift, inserted, fingerprint);
    }

    private static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
