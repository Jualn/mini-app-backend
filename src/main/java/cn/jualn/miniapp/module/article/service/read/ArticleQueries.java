package cn.jualn.miniapp.module.article.service.read;

import cn.jualn.miniapp.common.web.StrictJsonFields;

import cn.jualn.miniapp.module.article.entity.Article;
import cn.jualn.miniapp.module.article.entity.ArticleCategory;
import cn.jualn.miniapp.module.article.mapper.ArticleCategoryMapper;
import cn.jualn.miniapp.module.article.mapper.ArticleMapper;
import cn.jualn.miniapp.module.article.model.ArticleDetail;
import cn.jualn.miniapp.module.article.model.ArticleSummary;
import cn.jualn.miniapp.common.pagination.QueryBoundCursor;
import cn.jualn.miniapp.module.article.service.access.ArticleAvailability;
import cn.jualn.miniapp.module.article.service.content.ArticleContentFields;
import cn.jualn.miniapp.module.article.service.interaction.ArticleInteractions;
import cn.jualn.miniapp.web.PublicDisplay;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import java.time.LocalDateTime;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ArticleQueries {
    private final ArticleMapper articles;
    private final ArticleCategoryMapper categories;
    private final ArticleProjection projection;

    private final ArticleInteractions interactions;

    @Transactional(readOnly = true)
    public ArticleDetail getPublic(long id) {
        Article value = ArticleAvailability.require(articles.selectById(id));
        interactions.assertPublic(id);
        return projection.publicDetail(value);
    }

    @Transactional(readOnly = true)
    public PublicArticlePage listPublic(Long categoryId, String cursor, int pageSize, String sort) {
        return listPublic(categoryId, null, cursor, pageSize, sort);
    }

    @Transactional(readOnly = true)
    public PublicArticlePage listPublic(Long categoryId, Boolean includeChildren, String cursor, int pageSize, String sort) {
        return listPublic(categoryId, includeChildren, cursor, pageSize, sort, null, null);
    }

    @Transactional(readOnly = true)
    public PublicArticlePage listPublic(Long categoryId, Boolean includeChildren, String cursor, int size, String sort, String q, String sceneCode) {
        projection.size(size);
        if (!"-publishedAt".equals(sort)) StrictJsonFields.invalidQuery("#/sort", "Unsupported sort");
        projection.validateFilter(categoryId, includeChildren);
        if (q != null && (q.isBlank() || StrictJsonFields.length(q) > 120))
            StrictJsonFields.invalidQuery("#/q", "Invalid search text");
        if (sceneCode != null && !ArticleContentFields.SCENES.contains(sceneCode))
            StrictJsonFields.invalidQuery("#/sceneCode", "Unknown scene");
        boolean display = PublicDisplay.isAnonymousRead();
        var directory = sceneCode == null && !display ? List.<ArticleCategory>of()
                : categories.selectList(new LambdaQueryWrapper<ArticleCategory>());
        List<Long> roots = sceneCode == null && !display ? null : projection.sceneRoots(directory, sceneCode);
        if (display && categoryId != null && !projection.inScene(directory, roots, categoryId)) throw PublicDisplay.notFound();
        var effectiveScene = roots == null ? null : directory.stream().filter(c -> roots.contains(c.getId()) || roots.contains(c.getParentId())).map(c -> Arrays.asList(c.getId(), c.getParentId())).sorted(Comparator.comparing(row -> row.get(0))).toList();
        String context = "public/" + cn.jualn.miniapp.common.constant.UserContext.getUserId() + "/" + categoryId + "/" + Boolean.TRUE.equals(includeChildren) + "/-publishedAt/" + QueryBoundCursor.fingerprint(java.util.Arrays.asList(q, sceneCode, effectiveScene));
        if (display) context += "/display";
        String position = QueryBoundCursor.decode(cursor, context);
        LocalDateTime before = null;
        Long beforeId = null;
        if (position != null) try {
            String[] parts = position.split("\\|", -1);
            if (parts.length != 2) throw new IllegalArgumentException();
            before = LocalDateTime.parse(parts[0]);
            beforeId = Long.parseLong(parts[1]);
            if (beforeId <= 0) throw new IllegalArgumentException();
        } catch (IllegalArgumentException e) {
            throw QueryBoundCursor.invalid();
        }
        var rows = articles.publicPage(categoryId, Boolean.TRUE.equals(includeChildren), before, beforeId, size + 1, q, roots);
        boolean more = rows.size() > size;
        var page = more ? rows.subList(0, size) : rows;
        String next = null;
        if (more) {
            var last = page.get(page.size() - 1);
            next = QueryBoundCursor.encode(last.getPublishedAt() + "|" + last.getId(), context);
        }
        return new PublicArticlePage(projection.summaries(page), next);
    }

    @Transactional(readOnly = true)
    public Map<Long, ArticleSummary> publicSummaries(List<Long> ids) {
        if (ids.isEmpty()) return Map.of();
        if (ids.size() > 50) throw new IllegalArgumentException("Bounded page required");
        return projection.summaries(articles.publicByIds(ids)).stream().collect(java.util.stream.Collectors.toMap(ArticleSummary::id, java.util.function.Function.identity()));
    }

}
