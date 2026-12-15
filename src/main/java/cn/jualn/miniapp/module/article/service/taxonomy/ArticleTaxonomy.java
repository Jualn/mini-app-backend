package cn.jualn.miniapp.module.article.service.taxonomy;

import cn.jualn.miniapp.common.web.StrictJsonFields;

import cn.jualn.miniapp.common.web.StrongEtag;
import cn.jualn.miniapp.module.article.api.ArticleSafetyChecks;
import cn.jualn.miniapp.module.article.entity.ArticleCategory;
import cn.jualn.miniapp.module.article.mapper.ArticleCategoryMapper;
import cn.jualn.miniapp.module.article.model.ArticleCategoryDetail;
import cn.jualn.miniapp.module.article.service.access.ArticleAuthorization;
import cn.jualn.miniapp.module.article.service.access.ArticleAvailability;
import cn.jualn.miniapp.module.article.service.read.ArticleProjection;
import cn.jualn.miniapp.web.PublicDisplay;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ArticleTaxonomy {
    private final ArticleCategoryMapper categories;
    private final ArticleCategoryWriter writer;
    private final ArticleAuthorization authorization;
    private final ArticleSafetyChecks safety;
    private final ArticleProjection projection;

    public List<ArticleCategoryDetail> managedCategories() {
        authorization.require(ArticleAuthorization.Capability.CATEGORY_READ);
        return directory().stream().map(projection::categoryDetail).toList();
    }

    private List<ArticleCategory> directory() {
        return categories.selectList(new LambdaQueryWrapper<ArticleCategory>()
                .orderByAsc(ArticleCategory::getDisplayOrder, ArticleCategory::getId));
    }

    public List<ArticleCategoryDetail> publicCategories() {
        var directory = directory();
        if (PublicDisplay.isAnonymousRead()) {
            var roots = projection.sceneRoots(directory, null);
            return directory.stream().filter(c -> Boolean.TRUE.equals(c.getEnabled())
                    && (roots.contains(c.getId()) || roots.contains(c.getParentId()))).map(projection::categoryDetail).toList();
        }
        Set<Long> enabledRoots = new HashSet<>();
        directory.stream().filter(c -> c.getParentId() == null && Boolean.TRUE.equals(c.getEnabled())).forEach(c -> enabledRoots.add(c.getId()));
        return directory.stream().filter(c -> Boolean.TRUE.equals(c.getEnabled()) && (c.getParentId() == null || enabledRoots.contains(c.getParentId()))).map(projection::categoryDetail).toList();
    }

    public ArticleCategoryDetail category(long id) {
        authorization.require(ArticleAuthorization.Capability.CATEGORY_READ);
        return projection.categoryDetail(ArticleAvailability.require(categories.selectById(id)));
    }

    public ArticleCategoryDetail createCategory(SaveCategoryCommand command) {
        return saveCategory(null, command, null);
    }

    public ArticleCategoryDetail replaceCategory(long id, SaveCategoryCommand command, String ifMatch) {
        return saveCategory(id, command, ifMatch);
    }

    private ArticleCategoryDetail saveCategory(Long id, SaveCategoryCommand command, String ifMatch) {
        long operator = authorization.require(ArticleAuthorization.Capability.CATEGORY_MANAGE);
        if (command == null || command.name() == null || StrictJsonFields.blank(command.name()) || StrictJsonFields.length(command.name()) > 60
                || command.displayOrder() == null || command.displayOrder() < 0 || command.displayOrder() > 100000 || command.enabled() == null)
            StrictJsonFields.invalid("#", "Invalid category");
        if (id != null) {
            var current = ArticleAvailability.require(categories.selectById(id));
            StrongEtag.requireStrict(ifMatch, "article-category", id, current.getRevision());
        }
        safety.text(operator, StrictJsonFields.trim(command.name()));
        return projection.categoryDetail(writer.saveCategory(id, command, ifMatch));
    }
}
