package cn.jualn.miniapp.module.article.service.interaction;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.article.entity.Article;
import cn.jualn.miniapp.module.article.entity.ArticleCategory;
import cn.jualn.miniapp.module.article.mapper.ArticleCategoryMapper;
import cn.jualn.miniapp.module.article.mapper.ArticleMapper;
import cn.jualn.miniapp.module.article.model.ArticleStatistics;
import cn.jualn.miniapp.module.article.service.access.ArticleAvailability;
import cn.jualn.miniapp.module.article.service.read.ArticleProjection;
import cn.jualn.miniapp.web.PublicDisplay;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
@RequiredArgsConstructor
public class ArticleInteractions {
    private final ArticleMapper articles;
    private final ArticleCategoryMapper categories;
    private final ArticleProjection projection;

    public boolean isPubliclyVisible(long id) {
        if (!articles.visible(id)) return false;
        projection.effectiveOrganization(ArticleAvailability.require(articles.selectById(id)));
        return true;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public boolean isDisplayVisible(long id) {
        if (!isPubliclyVisible(id)) return false;
        var directory = categories.selectList(new LambdaQueryWrapper<ArticleCategory>());
        var row = articles.selectById(id);
        return row != null && projection.inScene(directory, projection.sceneRoots(directory, null), row.getCategoryId());
    }

    public void assertPublic(long id) {
        if (PublicDisplay.isAnonymousRead() ? !isDisplayVisible(id) : !isPubliclyVisible(id)) ArticleAvailability.require(null);
    }

    public String publicTitle(long id) {
        assertPublic(id);
        return articles.selectOne(new LambdaQueryWrapper<Article>().select(Article::getTitle).eq(Article::getId, id)).getTitle();
    }

    public void lockInteraction(long id, boolean newComment) {
        if (!TransactionSynchronizationManager.isActualTransactionActive())
            throw new IllegalStateException("Article interaction requires a transaction");
        Article value = ArticleAvailability.require(articles.lock(id));
        if (value.getDeletedAt() != null || !"PUBLISHED".equals(value.getPublishStatus())) ArticleAvailability.require(null);
        projection.effectiveOrganization(value);
        if (newComment && !Boolean.TRUE.equals(value.getCommentsEnabled()))
            throw ContractProblemException.conflict("comments-disabled", "Comments are disabled");
    }

    public void lockExisting(long id) {
        if (!TransactionSynchronizationManager.isActualTransactionActive())
            throw new IllegalStateException("Article mutation requires a transaction");
        ArticleAvailability.require(articles.lock(id));
    }

    public ArticleStatistics statistics(long id) {
        assertPublic(id);
        return projection.factStatistics(id);
    }

    public void rebuildStatistics(long id) {
        articles.writeStatistics(id, projection.factStatistics(id));
    }

}
