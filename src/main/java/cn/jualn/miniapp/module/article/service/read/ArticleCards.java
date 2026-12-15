package cn.jualn.miniapp.module.article.service.read;

import cn.jualn.miniapp.module.article.entity.Article;
import cn.jualn.miniapp.module.article.entity.ArticleCategory;
import cn.jualn.miniapp.module.article.mapper.ArticleCategoryMapper;
import cn.jualn.miniapp.module.article.mapper.ArticleMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import java.time.LocalDateTime;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ArticleCards {
    private final ArticleMapper articles;
    private final ArticleCategoryMapper categories;
    private final ArticleProjection projection;

    public record PublicCard(long id, String title, String summary, LocalDateTime publishedAt, Long coverAttachmentId) {
    }

    public record PublicOptions(List<PublicCard> items, long totalItems) {
    }

    public List<PublicCard> recentPublicCards(String scene, int limit) {
        var directory = categories.selectList(new LambdaQueryWrapper<ArticleCategory>());
        return articles.publicPage(null, false, null, null, limit, null, projection.sceneRoots(directory, scene))
                .stream().map(this::publicCard).toList();
    }

    public PublicCard publicCard(long id, boolean lock) {
        var rows = articles.publicOptions(id, null, 0, 1, lock);
        return rows.isEmpty() ? null : publicCard(rows.get(0));
    }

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
