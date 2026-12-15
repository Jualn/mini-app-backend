package cn.jualn.miniapp.module.article.service.management;

import cn.jualn.miniapp.common.web.StrictJsonFields;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.article.mapper.ArticleMapper;
import cn.jualn.miniapp.module.article.model.ArticleDetail;
import cn.jualn.miniapp.module.article.service.access.ArticleAvailability;
import cn.jualn.miniapp.module.article.service.access.ArticleOrganizationPolicy;
import cn.jualn.miniapp.module.article.service.read.ArticleProjection;
import cn.jualn.miniapp.module.learningtask.service.draft.LearningTaskArticleUsage;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ArticleAdminQueries {
    private final ArticleMapper articles;
    private final LearningTaskArticleUsage taskUsage;
    private final ArticleWriter writer;
    private final ArticleOrganizationPolicy organizations;
    private final ArticleProjection projection;

    public record Usage(boolean hasReferences, boolean canDelete, boolean hasActiveReferences, boolean canUnpublish) {}

    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public AdminArticlePage listAdmin(int page, int pageSize, String status, Long categoryId, Long publisherId, String q, String sort) {
        return listAdmin(page, pageSize, status, categoryId, null, publisherId, null, q, sort);
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public AdminArticlePage listAdmin(int page, int pageSize, String status, Long categoryId, Boolean includeChildren, Long publisherId, String q, String sort) {
        return listAdmin(page, pageSize, status, categoryId, includeChildren, publisherId, null, q, sort);
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public AdminArticlePage listAdmin(int page, int pageSize, String status, Long categoryId, Boolean includeChildren, Long publisherId, String publisherOrgId, String q, String sort) {
        return listAdmin(page, pageSize, status, categoryId, includeChildren, publisherId, publisherOrgId, q, sort, false);
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public ArticleDetail getAdmin(long id) {
        long actor = organizations.begin("article:read");
        var row = ArticleAvailability.require(articles.selectById(id));
        // Preserve the existing exact ARTICLE/read controlled legacy policy, never as write scope.
        if (projection.effectiveOrganization(row) != null && !organizations.readable(actor).contains(row.getPublisherOrgId()))
            ArticleAvailability.require(null);
        if (projection.effectiveOrganization(row) == null && row.getPublisherId() == null)
            throw ArticleOrganizationPolicy.unavailable();
        return projection.managementDetail(row);
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public AdminArticlePage listAdmin(int page, int size, String status, Long categoryId, Boolean includeChildren, Long publisherId, String publisherOrgId, String q, String sort, boolean deleted) {
        long actor = organizations.begin("article:read");
        projection.size(size);
        if (publisherId != null && publisherOrgId != null)
            StrictJsonFields.invalidQuery("#/publisherOrgId", "Publisher ID namespaces cannot be combined");
        var allowed = organizations.readable(actor);
        if (publisherOrgId != null) {
            if (publisherOrgId.isEmpty() || StrictJsonFields.length(publisherOrgId) > 128)
                StrictJsonFields.invalidQuery("#/publisherOrgId", "Invalid organization ID");
            organizations.requireReadOrganization(actor, publisherOrgId);
        }
        if (page < 1 || !Set.of("-updatedAt", "-createdAt", "-publishedAt").contains(sort) || (status != null && !Set.of("DRAFT", "PUBLISHED", "UNPUBLISHED").contains(status)))
            StrictJsonFields.invalidQuery("#", "Invalid list query");
        if (q != null && (q.isBlank() || StrictJsonFields.length(q) > 120))
            StrictJsonFields.invalidQuery("#/q", "Invalid search text");
        projection.validateFilter(categoryId, includeChildren);
        var rows = articles.adminPage(status, categoryId, Boolean.TRUE.equals(includeChildren), publisherId, publisherOrgId, allowed, q, sort, (long) (page - 1) * size, size, deleted);
        return new AdminArticlePage(rows.stream().map(projection::managementListItem).toList(), page, size, articles.adminCount(status, categoryId, Boolean.TRUE.equals(includeChildren), publisherId, publisherOrgId, allowed, q, deleted));
    }

    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public Usage learningTaskUsage(long id) {
        getAdmin(id);
        long actor = organizations.begin("article:read");
        var row = ArticleAvailability.require(articles.selectById(id));
        boolean references = taskUsage.hasReferences(id);
        boolean eligible = false;
        if (row.getDeletedAt() == null && !"PUBLISHED".equals(row.getPublishStatus())) {
            try {
                writer.deletionProof(actor, row);
                eligible = true;
            } catch (ContractProblemException e) {
                if (e.getStatus().is5xxServerError()) throw e;
            }
        }
        boolean active = taskUsage.hasActiveReferences(id), canUnpublish = false;
        if (row.getDeletedAt() == null && "PUBLISHED".equals(row.getPublishStatus())) {
            try {
                organizations.check(actor, "article:unpublish", row, null, false);
                canUnpublish = !active;
            } catch (ContractProblemException e) {
                if (e.getStatus().is5xxServerError()) throw e;
            }
        }
        return new Usage(references, eligible && !references, active, canUnpublish);
    }

}
