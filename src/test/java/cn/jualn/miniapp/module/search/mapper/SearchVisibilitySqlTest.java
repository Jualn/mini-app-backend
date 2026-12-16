package cn.jualn.miniapp.module.search.mapper;

import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class SearchVisibilitySqlTest {
    private final Configuration configuration = new Configuration();

    @BeforeEach
    void loadMapper() throws IOException {
        String resource = "mapper/SearchDocMapper.xml";
        try (var xml = getClass().getClassLoader().getResourceAsStream(resource)) {
            new XMLMapperBuilder(xml, configuration, resource, configuration.getSqlFragments()).parse();
        }
    }

    @Test
    void anonymousReadersDoNotCountOrListRestrictedOrUnpublishedActivities() {
        var visibility = new SearchDocMapper.Visibility(null, List.of());
        for (String sql : activityQueries(visibility)) {
            assertThat(sql).contains("a.publish_status = 1 AND a.deleted_at IS NULL",
                            "NOT EXISTS ( SELECT 1 FROM activity_management am WHERE am.activity_id=a.id",
                            "am.visibility!='PUBLIC'")
                    .doesNotContain("visiblePersonIds", "visibleOrganizationId");
        }
    }

    @Test
    void countsAndResultsUseTheSameBoundPersonAndOrganizationScope() {
        for (String sql : activityQueries(new SearchDocMapper.Visibility("person-X", List.of("org-Y", "org-Z")))) {
            assertThat(sql).contains("a.publish_status = 1 AND a.deleted_at IS NULL",
                            "am.organization_id IN ( ? , ? )", "JSON_QUOTE(?)", "visiblePersonIds", "visibleOrganizationId")
                    .doesNotContain("person-X", "org-Y", "org-Z");
        }
        for (String sql : activityQueries(new SearchDocMapper.Visibility("person-X", List.of()))) {
            assertThat(sql).contains("JSON_QUOTE(?)", "visiblePersonIds").doesNotContain("visibleOrganizationId");
        }
    }

    @Test
    void aMissingOrWronglyTypedAudienceCannotSatisfyTheVisibilityPredicate() {
        for (String sql : activityQueries(new SearchDocMapper.Visibility("person-X", List.of("org-Y")))) {
            assertThat(sql).contains("AND NOT COALESCE(", ", FALSE)",
                    "JSON_TYPE(JSON_EXTRACT(am.management,'$.visiblePersonIds'))='ARRAY'",
                    "JSON_LENGTH(am.management,'$.visiblePersonIds') BETWEEN 1 AND 1000",
                    "JSON_TYPE(JSON_EXTRACT(am.management,'$.visibleOrganizationId'))='STRING'");
        }
    }

    @Test
    void countsAndResultsRetainCurrentPostVisibilityAndTemporaryDeadline() {
        var visibility = new SearchDocMapper.Visibility(null, List.of());
        var counts = sql("selectTabCounts", 1, visibility);
        assertThat(counts).contains("sd.target_type IN (1, 2)");
        for (String sql : List.of(sql("selectSearchResults", 1, visibility), sql("selectSearchResults", 0, visibility), counts)) {
            assertThat(sql).contains("p.deleted_at IS NULL AND p.post_type='NORMAL' AND p.status=2 AND p.admin_hidden=FALSE",
                    "NOT EXISTS (SELECT 1 FROM post_growth_record g WHERE g.post_id=p.id)",
                    "p.audit_status=1 OR (p.audit_status=0 AND p.community_version=TRUE AND p.temporary_visible_until > NOW(6))");
        }
    }

    private List<String> activityQueries(SearchDocMapper.Visibility visibility) {
        return List.of(sql("selectSearchResults", 2, visibility), sql("selectTabCounts", 2, visibility));
    }

    private String sql(String method, int type, SearchDocMapper.Visibility visibility) {
        var statement = configuration.getMappedStatement(SearchDocMapper.class.getName() + "." + method);
        return statement.getBoundSql(Map.of("keyword", "robot", "targetType", type, "visibility", visibility, "limit", 20))
                .getSql().replaceAll("\\s+", " ").trim();
    }
}
