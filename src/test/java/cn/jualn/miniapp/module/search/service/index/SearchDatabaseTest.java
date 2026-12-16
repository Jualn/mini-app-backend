package cn.jualn.miniapp.module.search.service.index;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.module.activity.api.ParticipationAudience;
import cn.jualn.miniapp.module.activity.entity.Activity;
import cn.jualn.miniapp.module.activity.mapper.ActivityMapper;
import cn.jualn.miniapp.module.search.mapper.SearchDocMapper;
import cn.jualn.miniapp.module.search.service.index.SearchIndexOfflineMapper.Scope;
import cn.jualn.miniapp.module.search.service.index.SearchIndexOperations.Batch;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Only an independently verified, disposable MySQL 8.4 server and a new, empty, pre-created schema. */
@EnabledIfSystemProperty(named = "search.test.jdbcUrl",
        matches = "jdbc:mysql://127[.]0[.]0[.]1:[0-9]{1,5}/search_index_test_[a-z0-9]{1,32}")
class SearchDatabaseTest {
    private static final LocalDateTime PUBLISHED = LocalDateTime.of(2026, 12, 1, 8, 0);
    private static final String TOPIC = "晨读讲堂";
    private static final SearchDocMapper.Visibility MEMBER = new SearchDocMapper.Visibility("p1", List.of("org1"));
    private static final SearchDocMapper.Visibility ANONYMOUS = new SearchDocMapper.Visibility(null, List.of());
    private static DriverManagerDataSource source;
    private static JdbcTemplate db;
    private static SearchDocMapper search;
    private static ActivityMapper activities;

    @BeforeAll
    static void prepareEmptyDatabase() throws Exception {
        String url = System.getProperty("search.test.jdbcUrl");
        source = new DriverManagerDataSource(url + "?connectionTimeZone=%2B08:00&forceConnectionTimeZoneToSession=true",
                Objects.requireNonNull(System.getenv("SEARCH_INDEX_TEST_DB_USER")),
                Objects.requireNonNull(System.getenv("SEARCH_INDEX_TEST_DB_PASSWORD")));
        db = new JdbcTemplate(source);
        assertEquals(System.getProperty("search.test.serverUuid"), db.queryForObject("SELECT @@server_uuid", String.class));
        assertEquals(url.substring(url.lastIndexOf('/') + 1), db.queryForObject("SELECT DATABASE()", String.class));
        assertEquals("+08:00", db.queryForObject("SELECT @@session.time_zone", String.class));
        assertTrue(db.queryForObject("SELECT VERSION()", String.class).startsWith("8.4."));
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE()", Integer.class));
        var flyway = Flyway.configure().dataSource(source).load();
        flyway.migrate();
        flyway.validate();
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(source);
        factory.setMapperLocations(new ClassPathResource("mapper/ActivityAudienceProjection.xml"),
                new ClassPathResource("mapper/ActivityMapper.xml"), new ClassPathResource("mapper/SearchDocMapper.xml"));
        var session = new SqlSessionTemplate(Objects.requireNonNull(factory.getObject()));
        search = session.getMapper(SearchDocMapper.class);
        activities = session.getMapper(ActivityMapper.class);
    }

    @Test
    void pagedSearchUsesCurrentRelationsPerTypeEvenWhenLegacyTotalsAndIdsOverlap() {
        String keyword = "清泉研习";
        db.update("INSERT INTO post(id,user_id,content,status,audit_status,published_at,like_count) "
                + "VALUES(8101,42,?,2,1,?,89)", keyword, PUBLISHED);
        db.update("INSERT INTO activity(id,user_id,title,publish_status,published_at,like_count) "
                + "VALUES(8101,42,?,1,?,99)", keyword, PUBLISHED.plusSeconds(1));
        search.upsert(1, 8101L, keyword, 1, PUBLISHED);
        search.upsert(2, 8101L, keyword, 1, PUBLISHED.plusSeconds(1));
        db.update("INSERT INTO like_record(user_id,target_type,target_id) "
                + "VALUES(11,1,8101),(11,2,8101),(12,2,8101),(11,4,8101)");

        var hits = search.selectSearchResults(keyword, null, null, null, 20, ANONYMOUS);
        assertEquals(List.of(TargetType.ACTIVITY, TargetType.POST),
                hits.stream().map(SearchDocMapper.HitRow::targetType).toList());
        assertEquals(List.of(2, 1), hits.stream().map(SearchDocMapper.HitRow::likeCount).toList());
        assertEquals(2, activities.countLikes(8101L));
        assertEquals(1, db.update("DELETE FROM like_record WHERE target_type=1 AND target_id=8101"));
        assertEquals(0, search.selectSearchResults(keyword, 1, null, null, 1, ANONYMOUS).get(0).likeCount());
        assertEquals(2, search.selectSearchResults(keyword, 2, null, null, 1, ANONYMOUS).get(0).likeCount());
    }

    @Test
    void indexedActivitiesRequirePositiveCurrentAudienceEvidenceForListAndCount() {
        db.update("INSERT INTO activity(id,user_id,title,publish_status,published_at) VALUES(4101,42,?,1,?)", TOPIC, PUBLISHED);
        search.upsert(2, 4101L, TOPIC, 1, PUBLISHED);
        assertActivity(ANONYMOUS, true);
        db.update("INSERT INTO activity_management(activity_id,organization_id,visibility,management,unit_names) "
                + "VALUES(4101,'org1','PERSONS',JSON_OBJECT(),JSON_OBJECT())");
        assertActivity(MEMBER, false);
        for (String audience : List.of("null", "\"p1\"", "[]", "[\"p2\"]", "[\"P1\"]",
                "[\"p1\",1]", "[\"p1\",null]", "[[\"p1\"]]", "[\"p1\",{}]",
                "[\"p1\",\"\"]", "[\"p1\",\"\\t　\"]", "[\"p1\",\"p2\",\"p2\"]",
                "[\"p1\",\"" + "x".repeat(129) + "\"]", "[\"p1\",\"" + "🌱".repeat(65) + "\"]",
                personList(1001))) {
            db.update("UPDATE activity_management SET management=? WHERE activity_id=4101",
                    "{\"visiblePersonIds\":" + audience + "}");
            assertActivity(MEMBER, false);
        }
        for (String document : List.of(
                "{\"visibility\":\"ORGANIZATION\",\"visiblePersonIds\":[\"p1\"]}",
                "{\"owner\":{\"type\":\"PLATFORM\"},\"visiblePersonIds\":[\"p1\"]}",
                "{\"owner\":{\"type\":\"ORGANIZATION \",\"organizationId\":\"org1\"},\"visiblePersonIds\":[\"p1\"]}",
                "{\"visiblePersonIds\":[\"p1\"],\"visibleOrganizationId\":\"org1\"}")) {
            db.update("UPDATE activity_management SET management=? WHERE activity_id=4101", document);
            assertActivity(MEMBER, false);
        }
        db.update("UPDATE activity_management SET management=? WHERE activity_id=4101",
                "{\"visiblePersonIds\":" + personList(1000) + "}");
        assertActivity(MEMBER, true);
        db.update("UPDATE activity_management SET management=? WHERE activity_id=4101",
                "{\"visibility\":\"PERSONS\",\"owner\":{\"type\":\"ORGANIZATION\",\"organizationId\":\"org1\"},"
                        + "\"visiblePersonIds\":[\"P1\",\"p1\",\"" + "🌱".repeat(64) + "\"]}");
        assertActivity(MEMBER, true);
        db.update("UPDATE activity_management SET management=? WHERE activity_id=4101", "{\"visiblePersonIds\":[\"p1\"]}");
        assertActivity(ANONYMOUS, false);
        assertActivity(new SearchDocMapper.Visibility("p1", List.of("org2")), false);
        assertActivity(MEMBER, true);
        db.update("UPDATE activity_management SET visibility='ORGANIZATION',management=JSON_OBJECT() WHERE activity_id=4101");
        assertActivity(MEMBER, false);
        for (String target : List.of("null", "123", "[]", "{}", "\"\"", "\"  \"", "\"ORG1\"", "\"org1 \"",
                "\"org2\"", "\"" + "x".repeat(129) + "\"")) {
            db.update("UPDATE activity_management SET management=? WHERE activity_id=4101",
                    "{\"visibleOrganizationId\":" + target + "}");
            assertActivity(new SearchDocMapper.Visibility("p1", List.of("org1", "org2")), false);
        }
        db.update("UPDATE activity_management SET management=? WHERE activity_id=4101",
                "{\"visibleOrganizationId\":\"org1\",\"visiblePersonIds\":[\"p1\"]}");
        assertActivity(MEMBER, false);
        db.update("UPDATE activity_management SET management=? WHERE activity_id=4101", "{\"visibleOrganizationId\":\"org1\"}");
        assertActivity(MEMBER, true);
        assertActivity(new SearchDocMapper.Visibility("p1", List.of()), false);
        db.update("UPDATE activity_management SET organization_id=NULL WHERE activity_id=4101");
        assertActivity(MEMBER, true);
        db.update("UPDATE activity_management SET visibility='PERSONS',management=? WHERE activity_id=4101",
                "{\"visiblePersonIds\":[\"p1\"]}");
        assertActivity(new SearchDocMapper.Visibility("p1", List.of()), true);
        db.update("UPDATE activity_management SET visibility='PUBLIC',management=JSON_OBJECT() WHERE activity_id=4101");
        assertActivity(ANONYMOUS, true);
        db.update("UPDATE activity SET publish_status=2 WHERE id=4101");
        assertActivity(MEMBER, false);
        db.update("UPDATE activity SET publish_status=1,deleted_at=NOW() WHERE id=4101");
        assertActivity(MEMBER, false);
    }

    private static String personList(int size) {
        return IntStream.rangeClosed(1, size).mapToObj(id -> "\"p" + id + "\"")
                .collect(Collectors.joining(",", "[", "]"));
    }

    private static void assertActivity(SearchDocMapper.Visibility viewer, boolean visible) {
        var audience = new ParticipationAudience(viewer.person(), viewer.organizations());
        assertEquals(visible ? List.of(4101L) : List.of(),
                activities.selectPageActivities(null, null, TOPIC, null, false, null, audience, 20)
                        .stream().map(Activity::getId).toList());
        // Other cases in this pristine schema use higher IDs, so test this candidate at the page boundary.
        assertEquals(visible, activities.publicStageCandidates(4100, 1, false, audience)
                .stream().anyMatch(activity -> activity.getId() == 4101L));
        assertEquals(visible ? List.of(4101L) : List.of(), search.selectSearchResults(TOPIC, 2, null, null, 20, viewer)
                .stream().map(SearchDocMapper.HitRow::targetId).toList());
        assertEquals(visible ? List.of(new SearchDocMapper.CountRow(TargetType.ACTIVITY, 1L)) : List.of(),
                search.selectTabCounts(TOPIC, viewer));
    }

    @Test
    void offlineOperationRechecksThePlanAndOnlyAddsMissingApprovedPublicPosts() throws Exception {
        db.update("INSERT INTO post(id,user_id,content,status,audit_status,published_at) VALUES"
                + "(5101,42,'  海风读书  ',2,1,?),(5102,42,'新版',2,1,?),(5103,42,'成长',2,1,?),"
                + "(5104,42,'无日期',2,1,NULL),(5105,42,'未发布',1,0,?)",
                PUBLISHED, PUBLISHED, PUBLISHED, PUBLISHED);
        db.update("INSERT INTO post_growth_record(post_id,person_id,organization_id,record_type)"
                + " VALUES(5103,'p1','org1','GROWTH')");
        search.upsert(1, 5102L, "旧版", 0, PUBLISHED.minusDays(1));
        search.upsert(1, 5199L, "孤立", 1, PUBLISHED);
        var batch = batch(1, 5100, 5199);
        var preview = SearchIndexOperations.run(source, batch, null);
        assertEquals(6, preview.scanned());
        assertEquals(1, preview.missing());
        assertEquals(1, preview.undated());
        assertEquals(1, preview.scopes().get(Scope.GROWTH));
        assertEquals(1, preview.scopes().get(Scope.ORPHAN));
        assertEquals(1, preview.textDrift());
        assertEquals(1, preview.timeDrift());
        assertEquals(1, preview.statusDrift());
        assertEquals(0, preview.inserted());
        db.update("UPDATE post SET content='  明月读书  ' WHERE id=5101");
        assertThrows(IllegalStateException.class, () -> SearchIndexOperations.run(source, batch, preview.planSha256()));
        assertEquals(2, countDocuments(1, 5101, 5199));

        var reviewed = SearchIndexOperations.run(source, batch, null);
        var tx = new TransactionTemplate(new DataSourceTransactionManager(source));
        tx.executeWithoutResult(status -> {
            try {
                assertEquals(1, SearchIndexOperations.run(source, batch, reviewed.planSha256()).inserted());
                assertEquals(3, countDocuments(1, 5101, 5199));
                status.setRollbackOnly();
            } catch (Exception ex) {
                throw new AssertionError(ex);
            }
        });
        assertEquals(2, countDocuments(1, 5101, 5199));
        assertEquals(1, SearchIndexOperations.run(source, batch, reviewed.planSha256()).inserted());
        assertEquals(3, countDocuments(1, 5101, 5199));
        assertEquals("旧版", db.queryForObject("SELECT search_text FROM search_doc WHERE target_type=1 AND target_id=5102",
                String.class));
        assertEquals(List.of(5101L), search.selectSearchResults("明月读书", 1, null, null, 20, ANONYMOUS)
                .stream().map(SearchDocMapper.HitRow::targetId).toList());
        assertEquals(List.of(new SearchDocMapper.CountRow(TargetType.POST, 1L)),
                search.selectTabCounts("明月读书", ANONYMOUS));
        var after = SearchIndexOperations.run(source, batch, null);
        assertNull(after.planSha256());
        assertEquals(1, after.textDrift());
        assertThrows(IllegalStateException.class, () -> SearchIndexOperations.run(source, batch, reviewed.planSha256()));
    }

    @Test
    void offlineActivityRepairLeavesScopedAndRemovedActivitiesAlone() throws Exception {
        db.update("INSERT INTO activity(id,user_id,title,location,summary,publish_status,lifecycle_status,published_at) VALUES"
                + "(6101,42,'校庆','礼堂','合唱',1,2,?),(6102,42,'限成员',NULL,NULL,1,0,?),(6103,42,'下架',NULL,NULL,2,0,?)",
                PUBLISHED, PUBLISHED, PUBLISHED);
        db.update("INSERT INTO activity_management(activity_id,visibility,management,unit_names) "
                + "VALUES(6102,'PERSONS',JSON_OBJECT('visiblePersonIds',JSON_ARRAY('p1')),JSON_OBJECT())");
        var batch = batch(2, 6100, 6103);
        var preview = SearchIndexOperations.run(source, batch, null);
        assertEquals(1, preview.missing());
        assertEquals(1, preview.scopes().get(Scope.RESTRICTED));
        assertEquals(1, preview.scopes().get(Scope.UNPUBLISHED));
        assertEquals(1, SearchIndexOperations.run(source, batch, preview.planSha256()).inserted());
        assertEquals(1, countDocuments(2, 6101, 6103));
        assertEquals("校庆 礼堂 合唱", db.queryForObject("SELECT search_text FROM search_doc WHERE target_type=2 AND target_id=6101",
                String.class));
    }

    private static int countDocuments(int type, long first, long last) {
        return db.queryForObject("SELECT COUNT(*) FROM search_doc WHERE target_type=? AND target_id BETWEEN ? AND ?",
                Integer.class, type, first, last);
    }

    private static Batch batch(int type, long after, long through) {
        return new Batch(System.getProperty("search.test.jdbcUrl"), System.getProperty("search.test.serverUuid"),
                type, after, through, 100);
    }
}
