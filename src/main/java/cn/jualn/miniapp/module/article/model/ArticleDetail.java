package cn.jualn.miniapp.module.article.model;

import cn.jualn.miniapp.module.media.model.attachment.AttachmentMetadata;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.LocalDateTime;
import java.util.List;

public record ArticleDetail(Long id, String title, String summary, Long categoryId, Long publisherId,
 Long coverAttachmentId, JsonNode body, String plainText, boolean commentsEnabled, String publishStatus,
 Long revision, Long createdBy, Long updatedBy, LocalDateTime createdAt, LocalDateTime updatedAt,
 LocalDateTime publishedAt, LocalDateTime lastPublishedAt, ArticleCategoryDetail category, ArticlePublisherSnapshot publisher,
 ArticleStatistics statistics, List<AttachmentMetadata> media, String publisherOrgId, String publisherNameSnapshot, List<Long> attachmentIds, ArticleSource source, LocalDateTime deletedAt,Long deletedBy) {}
