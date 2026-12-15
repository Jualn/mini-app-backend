package cn.jualn.miniapp.module.article.model;

import java.time.LocalDateTime;

public record ArticlePublisherSnapshot(Long id, String displayName, Long revision, LocalDateTime updatedAt, Long updatedBy) {}
