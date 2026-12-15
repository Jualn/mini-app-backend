package cn.jualn.miniapp.module.article;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal;
import cn.jualn.miniapp.module.article.api.ArticleSafetyChecks;
import cn.jualn.miniapp.module.article.entity.Article;
import cn.jualn.miniapp.module.article.entity.ArticleCategory;
import cn.jualn.miniapp.module.article.mapper.ArticleCategoryMapper;
import cn.jualn.miniapp.module.article.mapper.ArticleMapper;
import cn.jualn.miniapp.module.article.mapper.ArticlePublisherMapper;
import cn.jualn.miniapp.module.article.service.access.ArticleAuthorization;
import cn.jualn.miniapp.module.article.service.access.ArticleOrganizationPolicy;
import cn.jualn.miniapp.module.article.service.content.ArticleBodyCodec;
import cn.jualn.miniapp.module.article.service.interaction.ArticleInteractions;
import cn.jualn.miniapp.module.article.service.management.ArticleAdminQueries;
import cn.jualn.miniapp.module.article.service.management.ArticleManagement;
import cn.jualn.miniapp.module.article.service.management.ArticleWriter;
import cn.jualn.miniapp.module.article.service.read.ArticleProjection;
import cn.jualn.miniapp.module.article.service.read.ArticleQueries;
import cn.jualn.miniapp.module.article.service.taxonomy.ArticleCategoryWriter;
import cn.jualn.miniapp.module.article.service.taxonomy.ArticleTaxonomy;
import cn.jualn.miniapp.module.interact.service.InteractionStatisticsService;
import cn.jualn.miniapp.module.learningtask.service.draft.LearningTaskArticleUsage;
import cn.jualn.miniapp.module.media.service.article.ArticleMediaService;
import cn.jualn.miniapp.module.media.api.MediaQueries;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Connection;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.util.AopTestUtils;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Real Spring transaction proxies and dispatch, with JDBC, policies and persistence as doubles. */
class ArticleCapabilitiesSpringTest {
    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement(proxyTargetClass = true)
    @Import({ArticleQueries.class, ArticleInteractions.class, ArticleAdminQueries.class, ArticleCategoryWriter.class, ArticleProjection.class, ArticleManagement.class, ArticleTaxonomy.class})
    static class Config {
        @Bean DataSourceTransactionManager transactions() throws Exception {
            var source = mock(DataSource.class);
            when(source.getConnection()).thenAnswer(call -> {
                var connection = mock(Connection.class);
                when(connection.getAutoCommit()).thenReturn(true);
                return connection;
            });
            return new DataSourceTransactionManager(source);
        }
        @Bean ArticleMapper articles() { return mock(ArticleMapper.class); }
        @Bean ArticleCategoryMapper categories() { return mock(ArticleCategoryMapper.class); }
        @Bean ArticlePublisherMapper publishers() { return mock(ArticlePublisherMapper.class); }
        @Bean AdminAuditJournal managementAudit() { return mock(AdminAuditJournal.class); }
        @Bean ArticleOrganizationPolicy organizations() { return mock(ArticleOrganizationPolicy.class); }
        @Bean MediaQueries media() { return mock(MediaQueries.class); }
        @Bean ObjectMapper json() { return new ObjectMapper(); }
        @Bean InteractionStatisticsService statistics() { return mock(InteractionStatisticsService.class); }
        @Bean LearningTaskArticleUsage usage() { return mock(LearningTaskArticleUsage.class); }
        @Bean ArticleAuthorization authorization() { return mock(ArticleAuthorization.class); }
        @Bean ArticleBodyCodec codec() { return mock(ArticleBodyCodec.class); }
        @Bean ArticleWriter writer() { return mock(ArticleWriter.class); }
        @Bean ArticleMediaService articleMedia() { return mock(ArticleMediaService.class); }
        @Bean ArticleSafetyChecks safety() { return mock(ArticleSafetyChecks.class); }
    }

    @Test void adminDetailsStayScopedAndReadOnlyPublicCallsNeverAcquireManagementRights() {
        try (var context = new AnnotationConfigApplicationContext(Config.class)) {
            var rows = context.getBean(ArticleMapper.class);
            var policy = AopTestUtils.<ArticleOrganizationPolicy>getUltimateTargetObject(
                    context.getBean(ArticleOrganizationPolicy.class));
            var article = new Article();
            article.setId(27L);
            article.setBody("{}");
            article.setOrganizationRepresentation(true);
            article.setPublisherOrgId("branch-a");
            article.setPublisherNameSnapshot("A");
            when(rows.selectById(27L)).thenReturn(article);
            when(policy.begin("article:read")).thenAnswer(call -> {
                assertTrue(TransactionSynchronizationManager.isActualTransactionActive());
                assertEquals(Connection.TRANSACTION_REPEATABLE_READ,
                        TransactionSynchronizationManager.getCurrentTransactionIsolationLevel());
                return 9L;
            });
            when(policy.readable(9L)).thenReturn(List.of("branch-b"), List.of("branch-a"));
            var admin = context.getBean(ArticleAdminQueries.class);
            assertEquals(404, assertThrows(ContractProblemException.class, () -> admin.getAdmin(27)).getStatus().value());
            assertEquals("A", admin.getAdmin(27).publisherNameSnapshot());
            when(rows.visible(27L)).thenAnswer(call -> {
                assertTrue(TransactionSynchronizationManager.isCurrentTransactionReadOnly());
                return false;
            });
            var access = context.getBean(ArticleQueries.class);
            assertEquals(404, assertThrows(ContractProblemException.class, () -> access.getPublic(27)).getStatus().value());
            assertThrows(IllegalStateException.class, () -> context.getBean(ArticleInteractions.class).lockInteraction(27, true));
            verify(policy, times(2)).begin("article:read");
            verify(rows, never()).lock(27L);
            assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
        }
    }

    @Test void categoryDetailRetainsItsOwnPermissionAndRevision() {
        try (var context = new AnnotationConfigApplicationContext(Config.class)) {
            var row = new ArticleCategory();
            row.setId(6L);
            row.setDisplayOrder(3);
            row.setRevision(2L);
            var auth = context.getBean(ArticleAuthorization.class);
            var mapper = context.getBean(ArticleCategoryMapper.class);
            when(mapper.selectById(6L)).thenReturn(row);
            assertEquals(2L, context.getBean(ArticleTaxonomy.class).category(6).revision());
            var calls = inOrder(auth, mapper);
            calls.verify(auth).require(ArticleAuthorization.Capability.CATEGORY_READ);
            calls.verify(mapper).selectById(6L);
        }
    }
}
