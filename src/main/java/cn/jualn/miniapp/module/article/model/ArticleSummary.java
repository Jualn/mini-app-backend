package cn.jualn.miniapp.module.article.model;

import cn.jualn.miniapp.module.media.bo.MediaAttachmentBO;
import java.time.LocalDateTime;
import java.util.List;

/** Bounded list projection used by public pages and available favorites, without the body. */
public record ArticleSummary(Long id, String title, String summary, Long publisherId,
        Long coverAttachmentId, boolean commentsEnabled, LocalDateTime publishedAt,
        ArticleCategoryDetail category, ArticlePublisherSnapshot publisher,
        ArticleStatistics statistics, List<MediaAttachmentBO> media, String publisherOrgId,
        String publisherNameSnapshot) {}
