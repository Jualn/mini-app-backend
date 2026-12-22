package cn.jualn.miniapp.module.article.service.read;

import cn.jualn.miniapp.common.web.StrictJsonFields;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.article.api.ArticleReferenceReadService;
import cn.jualn.miniapp.module.article.entity.Article;
import cn.jualn.miniapp.module.article.entity.ArticleCategory;
import cn.jualn.miniapp.module.article.mapper.ArticleCategoryMapper;
import cn.jualn.miniapp.module.article.mapper.ArticleMapper;
import cn.jualn.miniapp.module.article.mapper.ArticlePublisherMapper;
import cn.jualn.miniapp.common.pagination.QueryBoundCursor;
import cn.jualn.miniapp.module.article.service.access.ArticleAvailability;
import cn.jualn.miniapp.module.article.service.access.ArticleOrganizationPolicy;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class ArticleReferences implements ArticleReferenceReadService {
    private final ArticleMapper articles;
    private final ArticlePublisherMapper publishers;
    private final ArticleCategoryMapper categories;

    public ArticleReferences(ArticleMapper articles, ArticlePublisherMapper publishers, ArticleCategoryMapper categories) {
        this.articles = articles;
        this.publishers = publishers;
        this.categories = categories;
    }

    @Override
    public Options options(String q, String cursor, int size, String binding) {
        return options(q, cursor, size, binding, null, "-publishedAt");
    }

    @Override
    public Options options(String q, String cursor, int size, String binding, Long categoryId, String sort) {
        if (size < 1 || size > 50 || q != null && (q.isBlank() || StrictJsonFields.length(q) > 120))
            StrictJsonFields.invalidQuery("#", "Invalid Article options query");
        if (!Set.of("-publishedAt", "publishedAt").contains(sort)) StrictJsonFields.invalidQuery("sort", "Invalid time order");
        var directory = categories.selectList(Wrappers.lambdaQuery(ArticleCategory.class)
                .select(ArticleCategory::getId, ArticleCategory::getName, ArticleCategory::getParentId)
                .orderByAsc(ArticleCategory::getDisplayOrder, ArticleCategory::getId));
        String context = "task-article-options/" + binding + "/" + QueryBoundCursor.fingerprint(Arrays.asList(q, categoryId, sort,
                directory.stream().map(c -> new Category(c.getId(), c.getName(), c.getParentId())).toList()));
        var position = QueryBoundCursor.decode(cursor, context);
        java.time.LocalDateTime at = null;
        Long id = null;
        if (position != null) try {
            var parts = position.split("\\|", -1);
            if (parts.length != 2) throw new IllegalArgumentException();
            at = java.time.LocalDateTime.parse(parts[0]);
            id = Long.valueOf(parts[1]);
            if (id <= 0) throw new IllegalArgumentException();
        } catch (IllegalArgumentException e) {
            throw QueryBoundCursor.invalid();
        }
        var rows = articles.referencePage(categoryId, at, id, size + 1, q, "publishedAt".equals(sort));
        boolean more = rows.size() > size;
        var page = more ? rows.subList(0, size) : rows;
        var oldIds = page.stream().filter(a -> !Boolean.TRUE.equals(a.getOrganizationRepresentation()))
                .map(Article::getPublisherId).filter(java.util.Objects::nonNull).distinct().toList();
        var old = new java.util.HashMap<Long, String>();
        if (!oldIds.isEmpty()) publishers.selectByIds(oldIds).forEach(p -> old.put(p.getId(), p.getDisplayName()));
        var items = page.stream().map(a -> {
            boolean org = Boolean.TRUE.equals(a.getOrganizationRepresentation());
            if (!org && a.getPublisherId() == null)
                throw ArticleOrganizationPolicy.unavailable();
            return new Option(a.getId(), a.getTitle(), a.getPublishedAt(), org ? a.getPublisherNameSnapshot() : null,
                    org ? null : new Publisher(a.getPublisherId(), ArticleAvailability.require(old.get(a.getPublisherId()))), a.getCategoryId());
        }).toList();
        var last = page.isEmpty() ? null : page.get(page.size() - 1);
        return new Options(items, more ? QueryBoundCursor.encode(last.getPublishedAt() + "|" + last.getId(), context) : null,
                directory.stream().map(c -> new Category(c.getId(), c.getName(), c.getParentId())).toList());
    }

    @Override
    public void requirePublicReference(long id) {
        try {
            if (TransactionSynchronizationManager.isActualTransactionActive()) {
                lockPublicReference(id);
            } else {
                var row = articles.selectById(id);
                if (row == null || row.getDeletedAt() != null || !"PUBLISHED".equals(row.getPublishStatus()))
                    throw ArticleOrganizationPolicy.unavailable();
                requireReadableIdentity(row);
            }
        } catch (DataAccessException e) {
            var error = ContractProblemException.serviceUnavailable("Article availability is unknown");
            error.initCause(e);
            throw error;
        }
    }

    private void lockPublicReference(long id) {
        ArticleAvailability.require(articles.lockGuard());
        var row = articles.lock(id);
        if (row == null || row.getDeletedAt() != null || !"PUBLISHED".equals(row.getPublishStatus()))
            throw ArticleOrganizationPolicy.unavailable();
        requireReadableIdentity(row);
    }

    private void requireReadableIdentity(Article row) {
        if (row.getPublisherId() != null)
            return; // Existing verified legacy Publisher display remains a public read branch.
        if (row.getPublisherOrgId() == null || row.getPublisherNameSnapshot() == null || articles.organizationAudited(row.getId()) == 0)
            throw ArticleOrganizationPolicy.unavailable();
    }

    @Override
    public Set<Long> publiclyVisibleIds(Set<Long> ids) {
        if (ids.isEmpty()) {
            return Set.of();
        }
        return articles.publicByIds(List.copyOf(ids)).stream().peek(a -> {
            if (!Boolean.TRUE.equals(a.getOrganizationRepresentation()) && a.getPublisherId() == null)
                throw ArticleOrganizationPolicy.unavailable();
        }).map(Article::getId).collect(Collectors.toUnmodifiableSet());
    }

    @Override
    public String publicTitle(long articleId) {
        var rows = articles.publicByIds(List.of(articleId));
        if (rows.isEmpty()) return null;
        var article = rows.get(0);
        requireReadableIdentity(article);
        return article.getTitle();
    }
}
