package cn.jualn.miniapp.module.article.service;

import cn.jualn.miniapp.common.web.StrongEtag;
import cn.jualn.miniapp.module.article.bo.*;
import cn.jualn.miniapp.module.article.entity.*;
import cn.jualn.miniapp.module.article.mapper.*;
import cn.jualn.miniapp.web.PublicDisplay;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;

import java.util.*;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ArticleTaxonomy {
    private final ArticleCategoryMapper categories;
    private final ArticleWriter writer;
    private final ArticleAuthorization authorization;
    private final ArticleSafetyChecks safety;
    private final ArticleProjection projection;

    public List<ArticleCategoryBO> categories(boolean controlled) {
        if (controlled) authorization.require(ArticleAuthorization.Capability.CATEGORY_READ);
        var directory = categories.selectList(new LambdaQueryWrapper<ArticleCategory>().orderByAsc(ArticleCategory::getDisplayOrder, ArticleCategory::getId));
        if (!controlled && PublicDisplay.isAnonymousRead()) {
            var roots = projection.sceneRoots(directory, null);
            return directory.stream().filter(c -> Boolean.TRUE.equals(c.getEnabled())
                    && (roots.contains(c.getId()) || roots.contains(c.getParentId()))).map(projection::categoryBO).toList();
        }
        Set<Long> enabledRoots = new HashSet<>();
        directory.stream().filter(c -> c.getParentId() == null && Boolean.TRUE.equals(c.getEnabled())).forEach(c -> enabledRoots.add(c.getId()));
        return directory.stream().filter(c -> controlled || (Boolean.TRUE.equals(c.getEnabled()) && (c.getParentId() == null || enabledRoots.contains(c.getParentId())))).map(projection::categoryBO).toList();
    }

    public ArticleCategoryBO category(long id) {
        authorization.require(ArticleAuthorization.Capability.CATEGORY_READ);
        return projection.categoryBO(ArticleWriter.require(categories.selectById(id)));
    }

    public ArticleCategoryBO createCategory(ArticleCategorySaveBO command) {
        return saveCategory(null, command, null);
    }

    public ArticleCategoryBO replaceCategory(long id, ArticleCategorySaveBO command, String ifMatch) {
        return saveCategory(id, command, ifMatch);
    }

    private ArticleCategoryBO saveCategory(Long id, ArticleCategorySaveBO command, String ifMatch) {
        long operator = authorization.require(ArticleAuthorization.Capability.CATEGORY_MANAGE);
        if (command == null || command.name() == null || ArticleBodyCodec.blank(command.name()) || ArticleBodyCodec.length(command.name()) > 60
                || command.displayOrder() == null || command.displayOrder() < 0 || command.displayOrder() > 100000 || command.enabled() == null)
            ArticleBodyCodec.invalid("#", "Invalid category");
        if (id != null) {
            var current = ArticleWriter.require(categories.selectById(id));
            StrongEtag.requireStrict(ifMatch, "article-category", id, current.getRevision());
        }
        safety.text(operator, ArticleBodyCodec.trim(command.name()));
        return projection.categoryBO(writer.saveCategory(id, command, ifMatch));
    }
}
