package cn.jualn.miniapp.module.search.service.index;

import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.module.search.mapper.SearchDocMapper;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
        factory.setMapperLocations(new ClassPathResource("mapper/SearchDocMapper.xml"));
        search = new SqlSessionTemplate(Objects.requireNonNull(factory.getObject())).getMapper(SearchDocMapper.class);
    }

    @Test
    void indexedActivitiesRequirePositiveCurrentAudienceEvidenceForListAndCount() {
        db.update("INSERT INTO activity(id,user_id,title,publish_status,published_at) VALUES(4101,42,?,1,?)", TOPIC, PUBLISHED);
        search.upsert(2, 4101L, TOPIC, 1, PUBLISHED);
        assertActivity(ANONYMOUS, true);
        db.update("INSERT INTO activity_management(activity_id,organization_id,visibility,management,unit_names) "
                + "VALUES(4101,'org1','PERSONS',JSON_OBJECT(),JSON_OBJECT())");
        assertActivity(MEMBER, false);
        for (String audience : List.of("null", "\"p1\"", "[]", "[\"p2\"]")) {
            db.update("UPDATE activity_management SET management=? WHERE activity_id=4101",
                    "{\"visiblePersonIds\":" + audience + "}");
            assertActivity(MEMBER, false);
        }
        db.update("UPDATE activity_management SET management=? WHERE activity_id=4101", "{\"visiblePersonIds\":[\"p1\"]}");
        assertActivity(ANONYMOUS, false);
        assertActivity(new SearchDocMapper.Visibility("p1", List.of("org2")), false);
        assertActivity(MEMBER, true);
        db.update("UPDATE activity_management SET visibility='ORGANIZATION',management=JSON_OBJECT() WHERE activity_id=4101");
        assertActivity(MEMBER, false);
        db.update("UPDATE activity_management SET management=? WHERE activity_id=4101", "{\"visibleOrganizationId\":\"org1\"}");
        assertActivity(MEMBER, true);
        db.update("UPDATE activity SET publish_status=2 WHERE id=4101");
        assertActivity(MEMBER, false);
    }

    private static void assertActivity(SearchDocMapper.Visibility viewer, boolean visible) {
        assertEquals(visible ? List.of(4101L) : List.of(), search.selectSearchResults(TOPIC, 2, null, null, 20, viewer)
                .stream().map(SearchDocMapper.HitRow::targetId).toList());
        assertEquals(visible ? List.of(new SearchDocMapper.CountRow(TargetType.ACTIVITY, 1L)) : List.of(),
                search.selectTabCounts(TOPIC, viewer));
    }
}
