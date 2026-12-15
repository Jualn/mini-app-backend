package cn.jualn.miniapp.module.article.service;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.article.bo.*;
import cn.jualn.miniapp.module.article.entity.*;
import cn.jualn.miniapp.module.article.mapper.*;
import cn.jualn.miniapp.web.PublicDisplay;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;

import java.time.LocalDateTime;
import java.util.*;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
@RequiredArgsConstructor
public class ArticleServiceImpl implements ArticleService {
    private final ArticleMapper articles;
    private final ArticleCategoryMapper categories;
    private final ArticleProjection projection;

    @Override
    @Transactional(readOnly = true)
    public ArticleBO getPublic(long id) {
        Article value = ArticleWriter.require(articles.selectById(id));
        assertPublic(id);
        return projection.result(value, true, true);
    }

    @Override
    public boolean isPubliclyVisible(long id) {
        if (!articles.visible(id)) return false;
        projection.effectiveOrganization(ArticleWriter.require(articles.selectById(id)));
        return true;
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public boolean isDisplayVisible(long id) {
        if (!isPubliclyVisible(id)) return false;
        var directory = categories.selectList(new LambdaQueryWrapper<ArticleCategory>());
        var row = articles.selectById(id);
        return row != null && projection.inScene(directory, projection.sceneRoots(directory, null), row.getCategoryId());
    }

    @Override
    public void assertPublic(long id) {
        if (PublicDisplay.isAnonymousRead() ? !isDisplayVisible(id) : !isPubliclyVisible(id)) ArticleWriter.require(null);
    }

    @Override
    public String publicTitle(long id) {
        assertPublic(id);
        return articles.selectOne(new LambdaQueryWrapper<Article>().select(Article::getTitle).eq(Article::getId, id)).getTitle();
    }

    @Override
    public void lockInteraction(long id, boolean newComment) {
        if (!TransactionSynchronizationManager.isActualTransactionActive())
            throw new IllegalStateException("Article interaction requires a transaction");
        Article value = ArticleWriter.require(articles.lock(id));
        if (value.getDeletedAt() != null || !"PUBLISHED".equals(value.getPublishStatus())) ArticleWriter.require(null);
        projection.effectiveOrganization(value);
        if (newComment && !Boolean.TRUE.equals(value.getCommentsEnabled()))
            throw ContractProblemException.conflict("comments-disabled", "Comments are disabled");
    }

    @Override
    public void lockExisting(long id) {
        if (!TransactionSynchronizationManager.isActualTransactionActive())
            throw new IllegalStateException("Article mutation requires a transaction");
        ArticleWriter.require(articles.lock(id));
    }

    @Override
    public ArticleStatisticsBO statistics(long id) {
        assertPublic(id);
        return projection.factStatistics(id);
    }

    @Override
    public void rebuildStatistics(long id) {
        articles.writeStatistics(id, projection.factStatistics(id));
    }

    @Override
    @Transactional(readOnly = true)
    public ArticlePageBO listPublic(Long categoryId, Boolean includeChildren, String cursor, int size, String sort, String q, String sceneCode) {
        projection.size(size);
        if (!"-publishedAt".equals(sort)) ArticleBodyCodec.invalidQuery("#/sort", "Unsupported sort");
        projection.validateFilter(categoryId, includeChildren);
        if (q != null && (q.isBlank() || ArticleBodyCodec.length(q) > 120))
            ArticleBodyCodec.invalidQuery("#/q", "Invalid search text");
        if (sceneCode != null && !ArticleContentFields.SCENES.contains(sceneCode))
            ArticleBodyCodec.invalidQuery("#/sceneCode", "Unknown scene");
        boolean display = PublicDisplay.isAnonymousRead();
        var directory = sceneCode == null && !display ? List.<ArticleCategory>of()
                : categories.selectList(new LambdaQueryWrapper<ArticleCategory>());
        List<Long> roots = sceneCode == null && !display ? null : projection.sceneRoots(directory, sceneCode);
        if (display && categoryId != null && !projection.inScene(directory, roots, categoryId)) throw PublicDisplay.notFound();
        var effectiveScene = roots == null ? null : directory.stream().filter(c -> roots.contains(c.getId()) || roots.contains(c.getParentId())).map(c -> Arrays.asList(c.getId(), c.getParentId())).sorted(Comparator.comparing(row -> row.get(0))).toList();
        String context = "public/" + cn.jualn.miniapp.common.constant.UserContext.getUserId() + "/" + categoryId + "/" + Boolean.TRUE.equals(includeChildren) + "/-publishedAt/" + ArticleCursor.fingerprint(java.util.Arrays.asList(q, sceneCode, effectiveScene));
        if (display) context += "/display";
        String position = ArticleCursor.decode(cursor, context);
        LocalDateTime before = null;
        Long beforeId = null;
        if (position != null) try {
            String[] parts = position.split("\\|", -1);
            if (parts.length != 2) throw new IllegalArgumentException();
            before = LocalDateTime.parse(parts[0]);
            beforeId = Long.parseLong(parts[1]);
            if (beforeId <= 0) throw new IllegalArgumentException();
        } catch (IllegalArgumentException e) {
            throw ArticleCursor.invalid();
        }
        var rows = articles.publicPage(categoryId, Boolean.TRUE.equals(includeChildren), before, beforeId, size + 1, q, roots);
        boolean more = rows.size() > size;
        var page = more ? rows.subList(0, size) : rows;
        String next = null;
        if (more) {
            var last = page.get(page.size() - 1);
            next = ArticleCursor.encode(last.getPublishedAt() + "|" + last.getId(), context);
        }
        return new ArticlePageBO(projection.summaries(page), next);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, ArticleBO> publicSummaries(List<Long> ids) {
        if (ids.isEmpty()) return Map.of();
        if (ids.size() > 50) throw new IllegalArgumentException("Bounded page required");
        return projection.summaries(articles.publicByIds(ids)).stream().collect(java.util.stream.Collectors.toMap(ArticleBO::id, java.util.function.Function.identity()));
    }

    @Override
    public List<PublicCard> recentPublicCards(String scene, int limit) {
        var directory = categories.selectList(new LambdaQueryWrapper<ArticleCategory>());
        return articles.publicPage(null, false, null, null, limit, null, projection.sceneRoots(directory, scene))
                .stream().map(this::publicCard).toList();
    }

    @Override
    public PublicCard publicCard(long id, boolean lock) {
        var rows = articles.publicOptions(id, null, 0, 1, lock);
        return rows.isEmpty() ? null : publicCard(rows.get(0));
    }

    @Override
    public PublicOptions publicOptions(Long id, String titleQuery, long offset, int limit) {
        long total = articles.countPublicOptions(id, titleQuery);
        var rows = offset >= total ? List.<Article>of() : articles.publicOptions(id, titleQuery, offset, limit, false);
        return new PublicOptions(rows.stream().map(this::publicCard).toList(), total);
    }

    private PublicCard publicCard(Article row) {
        projection.effectiveOrganization(row);
        return new PublicCard(row.getId(), row.getTitle(), row.getSummary(), row.getPublishedAt(), row.getCoverAttachmentId());
    }
}
