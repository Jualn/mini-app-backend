package cn.jualn.miniapp.module.article.service;

import java.time.LocalDateTime;

import cn.jualn.miniapp.module.article.bo.*;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

public interface ArticleService {
    record PublicCard(long id, String title, String summary, LocalDateTime publishedAt, Long coverAttachmentId) {
    }

    record PublicOptions(List<PublicCard> items, long totalItems) {
    }

    List<PublicCard> recentPublicCards(String scene, int limit);
    boolean isDisplayVisible(long id);

    PublicCard publicCard(long id, boolean lock);

    PublicOptions publicOptions(Long id, String titleQuery, long offset, int limit);

    ArticleBO getPublic(long id);

    java.util.Map<Long, ArticleBO> publicSummaries(java.util.List<Long> ids);

    @Transactional(readOnly = true)
    default ArticlePageBO listPublic(Long categoryId, String cursor, int pageSize, String sort) {
        return listPublic(categoryId, null, cursor, pageSize, sort);
    }

    @Transactional(readOnly = true)
    default ArticlePageBO listPublic(Long categoryId, Boolean includeChildren, String cursor, int pageSize, String sort) {
        return listPublic(categoryId, includeChildren, cursor, pageSize, sort, null, null);
    }

    ArticlePageBO listPublic(Long categoryId, Boolean includeChildren, String cursor, int pageSize, String sort, String q, String sceneCode);

    boolean isPubliclyVisible(long id);

    void assertPublic(long id);

    void lockInteraction(long id, boolean newComment);

    void lockExisting(long id);

    String publicTitle(long id);

    ArticleStatisticsBO statistics(long id);

    void rebuildStatistics(long id);
}
